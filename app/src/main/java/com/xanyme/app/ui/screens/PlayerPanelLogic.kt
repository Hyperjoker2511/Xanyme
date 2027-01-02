package com.xanyme.app.ui.screens

import com.xanyme.app.data.StreamEngine
import kotlin.math.roundToInt

// ============================================================
// Pure logic for the player settings sheet: flat
// YouTube-style seven rows (Quality & Servers,
// Source, Subtitles, Audio, Playback speed,
// Display & Fit, More), one list at a time,
// tap-to-load servers
// (never parallel/background; explicit serial Load
// all only). Door strings PlayerScreen reads stay:
// Quality reports "server", Audio/Subs/Speed keep
// their doors, the list and other groups "player".
// No Compose here — unit-testable off-device.
// ============================================================

/** The flat seven settings rows, list order.
 *  Source sits directly under Quality & Servers
 *  (1.23.29: it was gone from the gear) and shows
 *  the current source name; tapping it opens the
 *  in-player source switcher, not a group page. */
internal val PLAYER_SETTINGS_GROUPS = listOf(
    "quality" to "Quality & Servers",
    "source" to "Source",
    "subtitles" to "Subtitles",
    "audio" to "Audio",
    "speed" to "Playback speed",
    "display" to "Display & Fit",
    "more" to "More"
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
    "subs", "subtitles" -> "subtitles"
    "server", "quality" -> "quality"
    // Source is a door to the switcher, never a
    // group page inside this sheet.
    "source" -> null
    "speed" -> "speed"
    "display", "layout", "fit" -> "display"
    // Legacy doors land in More, never a dead group.
    "more", "playback", "gestures", "advanced" -> "more"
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
    "quality" -> listOf("quality")
    "subtitles" -> listOf("subs")
    "audio" -> listOf("audio")
    "speed" -> listOf("speed")
    "display" -> listOf("fit", "bright")
    "more" -> listOf(
        "skipnext", "sleep", "lock", "decoder",
        "external", "stats", "download"
    )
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
        ""
    )
    .replace(Regex("\\s+"), " ")
    .trim()
    .ifBlank { "" }
    .uppercase()

/** Lazy keys for server rows: the slotId IS the
 *  identity, never a list position — a position key
 *  recycles one server's row state onto another
 *  when arrivals shift the list (ghost overlap).
 *  Slotless legacy rows fall back to their stable
 *  name identity, still position-free. */
internal fun serverSlotRowKey(slotId: String): String =
    "server:slot:" + slotId.trim()

internal fun serverPendingRowKey(
    slotId: String,
    name: String = ""
): String = if (slotId.isNotBlank()) {
    serverSlotRowKey(slotId)
} else {
    "server:slot:name:" + name.trim().lowercase()
}

internal fun serverDroppedRowKey(
    slotId: String,
    name: String = ""
): String = if (slotId.isNotBlank()) {
    // Same fixed-slot key as pending/ready
    // (1.23.30): one server keeps one row identity
    // as its state fills in — no rekey, no ghost.
    serverSlotRowKey(slotId)
} else {
    "server:dropped:name:" + name.trim().lowercase()
}

/** Extension position of one server slot
 *  (1.23.30): the index the extension listed it
 *  at, parsed from its slot identity
 *  ("slot:idx:N|fp:…", possibly inside a composite
 *  block identity) or carried as data on the
 *  pending row. -1 = not stated. Pure. */
internal fun serverExtensionIndex(
    slotId: String,
    hosterIndex: Int = -1
): Int {
    if (hosterIndex >= 0) return hosterIndex
    return Regex("""slot:idx:(-?\d+)""")
        .find(slotId)?.groupValues?.get(1)
        ?.toIntOrNull()?.takeIf { it >= 0 } ?: -1
}

/** One fixed server slot in the Quality list
 *  (1.23.30, behaviour copied from how other
 *  players present servers, own code): every
 *  listed server owns one slot from the start,
 *  its details fill in place, qualities group
 *  inside it. [key] never changes with state. */
internal sealed interface ServerListSlot {
    val key: String
    val extensionIndex: Int
    val failed: Boolean
    val fallbackIndex: Int

    data class Ready(
        val block: ServerTabBlock,
        override val key: String,
        override val extensionIndex: Int,
        override val fallbackIndex: Int
    ) : ServerListSlot {
        override val failed: Boolean get() = false
    }

    data class Pending(
        val row:
            com.xanyme.app.data.ExtensionBridge
                .PendingServerRow,
        override val key: String,
        override val extensionIndex: Int,
        override val fallbackIndex: Int
    ) : ServerListSlot {
        override val failed: Boolean get() = row.failed
    }

    data class Dropped(
        val name: String,
        val slotId: String,
        val droppedIndex: Int,
        override val key: String,
        override val extensionIndex: Int,
        override val fallbackIndex: Int
    ) : ServerListSlot {
        override val failed: Boolean get() = true
    }
}

/** Fixed-slot server order (1.23.30): stable
 *  extension order for every server that has not
 *  failed, failed servers settled at the end in
 *  extension order. Applied to the frozen panel
 *  snapshot only (entry / scroll-idle refresh),
 *  never as a live re-sort while details stream
 *  in or the viewer scrolls — a slot fills in
 *  place, it does not jump. Slots with no stated
 *  extension index keep their arrival order after
 *  the indexed ones. Pure. */
internal fun orderServerSlots(
    slots: List<ServerListSlot>
): List<ServerListSlot> = slots.sortedWith(
    compareBy<ServerListSlot> { it.failed }
        .thenBy {
            if (it.extensionIndex >= 0) {
                it.extensionIndex
            } else {
                Int.MAX_VALUE
            }
        }
        .thenBy { it.fallbackIndex }
)

/** Plain reason for a server/quality tap that did
 *  not play (1.23.30 gate: every listed server tap
 *  plays or says why — never a silent revert).
 *  The named causes stay distinct: rate-limit
 *  wait, server-blocked, our link handling,
 *  timeout. A real plain reason from the bridge
 *  is kept as-is; technical text never reaches
 *  the viewer. Pure. */
internal fun plainTapFailureReason(
    reason: String?,
    httpStatus: Int? = null
): String {
    val r = reason?.trim().orEmpty()
    val low = r.lowercase()
    return when {
        httpStatus == 429 || "429" in low ||
            "rate limit" in low ||
            "rate-limited" in low ||
            "too many requests" in low ||
            "asked us to wait" in low ->
            "Rate-limited (429) — wait a little, " +
                "then tap again"
        httpStatus == 403 || "403" in low ||
            "blocked" in low || "forbidden" in low ||
            "cloudflare" in low ||
            "browser check" in low ->
            "Server blocked us — try another server"
        "timed out" in low || "timeout" in low ||
            "took too long" in low ||
            "too slow" in low ->
            "Server took too long — tap to try again"
        "unusable link" in low ||
            "link shape" in low ||
            "link handling" in low ||
            "expected url scheme" in low ||
            "no scheme" in low ||
            "recognised" in low ||
            "recognized" in low ||
            "unsupported format" in low ||
            "conversion failed" in low ||
            "can't use" in low ||
            "cannot use" in low ->
            "Our link handling failed — " +
                "try another server"
        httpStatus == 404 || httpStatus == 410 ||
            "404" in low || "410" in low ||
            "gone on server" in low ||
            "no playable" in low ||
            "no video" in low ||
            "gave no" in low ||
            "has no episode" in low ->
            "Server has no playable video " +
                "for this episode"
        "list changed" in low || "stale" in low ->
            "Server list changed — reopen Quality"
        "not tried" in low || "never asked" in low ||
            "wasn't tried" in low ||
            "deadline" in low || "skipped" in low ->
            "We didn't get to try that server — " +
                "tap to try again"
        r.isBlank() ->
            "That server didn't answer — " +
                "tap to try again"
        // Technical chains stay in Diagnostics.
        "exception" in low || "http" in low ||
            "null" in low || r.length > 90 ->
            "That server didn't answer — " +
                "tap to try again"
        else -> r
    }
}

/** In-panel outcome for a tap that did not play:
 *  the server/quality named with its plain
 *  reason, never blank, never a silent revert
 *  to the previous row. Pure. */
internal fun tapFailureOutcome(
    label: String,
    reason: String?,
    httpStatus: Int? = null
): String {
    val name = label.trim().ifBlank { "That server" }
    return name + " — " +
        plainTapFailureReason(reason, httpStatus)
}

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
    listOf("sub", "soft", "dub", "hard", "multi", "")

internal fun qualityTypeSectionLabel(section: String): String =
    when (section) {
        "sub" -> "Sub"
        "soft" -> "Soft sub"
        "dub" -> "Dub"
        "hard" -> "Hard sub"
        "multi" -> "Sub & Dub"
        else -> "Type not stated"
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
    // One text at a time: the stated type/group
    // first; the fallback name is read only when it
    // states nothing. Opaque extension payloads are
    // never mined for type words.
    fun typesIn(words: String): Set<String> {
        val g = " " + words.lowercase()
            .replace(Regex("[^a-z0-9]+"), " ") + " "
        val found = mutableSetOf<String>()
        if (Regex("\\b(h sub|hard sub|hardsub|hardsubbed|hard)\\b")
                .containsMatchIn(g)
        ) found += "hard"
        if (Regex("\\b(soft sub|softsub|softsubbed|soft|multi sub|multisub)\\b")
                .containsMatchIn(g)
        ) found += "soft"
        if (Regex("\\b(dub|dubbed|dubbing)\\b")
                .containsMatchIn(g)
        ) found += "dub"
        // Bare Sub (incl. subbed/subs) is its own
        // type; the "sub" inside hard/soft sub is
        // already claimed above and must not also
        // count as bare Sub.
        val bare = g
            .replace(Regex("\\b(hard|soft|multi) sub\\b"), " ")
            .replace(Regex("\\b(hardsub|softsub|multisub)\\b"), " ")
        if (Regex("\\b(sub|subbed|subs)\\b")
                .containsMatchIn(bare)
        ) found += "sub"
        return found
    }
    val stated = typesIn(typeOrGroup)
        .ifEmpty { typesIn(fallback) }
    return when {
        stated.isEmpty() -> ""
        // Dual audio+subtitle server (Dub plus a
        // subtitle type): neutral, never forced
        // into either bucket.
        "dub" in stated && stated.size > 1 -> "multi"
        stated.size == 1 -> stated.first()
        // Hard+soft both stated: hard is what the
        // picture carries; soft+bare sub reads soft.
        "hard" in stated -> "hard"
        "soft" in stated -> "soft"
        else -> stated.first()
    }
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
): Int = if (volumeLevel < 0.99f) {
    // Below full player volume the level IS the
    // percent; a stale boost must not mask it
    // (50% level + old boost read as 150%).
    (volumeLevel * 100f).roundToInt().coerceIn(0, 200)
} else if (boostMb > 0) {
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

/** Server-level identity inside a row's stableKey:
 *  the stableKey is per-height
 *  (type|hoster|resolution|language|host|bw:N|pin:N),
 *  so drop the resolution, bandwidth and pin
 *  segments — what remains names the server (host
 *  included), and same-name/type/language twins on
 *  different hosts stay different servers. One
 *  server's 1080p/720p/bandwidth rows share this
 *  identity and never split into two blocks.
 *  Blank stays blank. */
internal fun stableServerIdentity(stableKey: String): String {
    // Real shape (qualityRowStableKey):
    // type|hoster|resolution|language|host|bw:N|pin:N
    // (a bandwidth row may append one more bw:).
    // Resolution, bandwidth and master pin are
    // per-quality facts, never server identity:
    // drop every bw:/pin: segment wherever it sits
    // and the numeric resolution segment (index 2
    // in the stated shape; a shorter legacy key
    // keeps its segments untouched).
    val parts = stableKey.trim().lowercase()
        .split("|").map { it.trim() }
        .filter {
            !it.startsWith("bw:") &&
                !it.startsWith("pin:")
        }.toMutableList()
    if (parts.all { it.isBlank() }) return ""
    if (parts.size >= 5 &&
        parts[2].toIntOrNull() != null
    ) {
        parts.removeAt(2)
    }
    return parts.joinToString("|")
}

/** One server choice in the merged Server tab: a
 *  section header above it, the server named once,
 *  its quality rows inside it. */
internal data class ServerTabBlock(
    val key: String,
    // Full identity of this ready server (base +
    // slotId + stable identity); the row key derives
    // from it, never from position, and twins never
    // share it.
    val slotId: String = "",
    val sectionHeader: String,
    val group: String,
    val server: String,
    val language: String,
    val rows: List<IndexedValue<StreamEngine.QualityPanelRow>>
)

/**
 * Server blocks in the frozen entry order: section
 * headers from the entries, rows grouped by server
 * identity (group + server + language + slotId +
 * stable server identity — the same server in
 * Japanese and English stays two choices, and
 * same-name/type/language twins with different
 * slots or link hosts stay separate reachable rows
 * whose qualities are never deduped across twins),
 * first occurrence wins the position, later arrivals
 * of the same server join its block instead of
 * repeating the name. A row stating no slot/stable
 * identity joins the one block of its base identity
 * when that is unambiguous, and an identified row
 * adopts an earlier identity-less block of the same
 * base instead of splitting one server in two.
 * Rows no entry carries append at the end, grouped
 * the same way.
 */
internal fun buildServerTabBlocks(
    entries: List<StreamEngine.QualityEntry>,
    rows: List<StreamEngine.QualityPanelRow>
): List<ServerTabBlock> {
    val blocks = LinkedHashMap<String, ServerTabBlock>()
    // Base identity (group+server+language) per block
    // key, and whether the block carries a stated
    // slot/stable identity beyond the base.
    val baseByKey = mutableMapOf<String, String>()
    val identifiedKeys = mutableSetOf<String>()
    fun add(section: String, pos: Int) {
        val row = rows.getOrNull(pos) ?: return
        val base = qualityServerKey(
            row.group, row.server, row.language
        )
        // One stated slot IS the server: rows of the
        // same slot never split (whatever stableKey /
        // language / type each row states), distinct
        // slots never collapse (same name/type twins
        // stay two reachable blocks). Slotless rows
        // identify by stable server identity alone;
        // only a row stating neither falls back to
        // the base name identity.
        val slot = row.slotId.trim().lowercase()
        val stable = stableServerIdentity(row.stableKey)
        val identified = slot.isNotBlank() ||
            stable.isNotBlank()
        val identity = when {
            slot.isNotBlank() -> "slot:" + slot
            stable.isNotBlank() -> "stable:" + stable
            else -> base
        }
        var key = serverSlotRowKey(identity)
        if (!identified && blocks[key] == null) {
            // Identity-less row: join the single
            // identified block of this base when
            // there is exactly one; with twins
            // present it cannot be attributed, so
            // it keeps its own reachable block.
            val sameBase = blocks.keys.filter {
                baseByKey[it] == base
            }
            if (sameBase.size == 1) key = sameBase[0]
        }
        if (identified && blocks[key] == null) {
            // Adopt an earlier identity-less block of
            // this base (same server, identity stated
            // only on later rows) when no identified
            // block of the base exists yet — rekey it
            // in place so its position is kept. Once
            // twins exist, never adopt into one.
            val slotlessKey = serverSlotRowKey(base)
            val identifiedSameBase = blocks.keys.any {
                baseByKey[it] == base &&
                    it in identifiedKeys
            }
            val slotless = blocks[slotlessKey]
            if (slotless != null && !identifiedSameBase) {
                val rebuilt =
                    LinkedHashMap<String, ServerTabBlock>()
                for ((k, v) in blocks) {
                    if (k == slotlessKey) {
                        rebuilt[key] = v.copy(
                            key = key, slotId = identity
                        )
                    } else {
                        rebuilt[k] = v
                    }
                }
                blocks.clear()
                blocks.putAll(rebuilt)
                baseByKey.remove(slotlessKey)
                baseByKey[key] = base
                identifiedKeys += key
            }
        }
        val existing = blocks[key]
        if (existing == null) {
            baseByKey[key] = base
            if (identified) identifiedKeys += key
            blocks[key] = ServerTabBlock(
                key = key,
                slotId = identity,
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
            blocks[key] = existing.copy(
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
    val isMasterAuto: Boolean = false,
    // Link identity for plan dedupe (1.23.37):
    // slot, stated title, type and audio/subtitle
    // language — two links differing in any of
    // these are distinct qualities, never merged
    // by height alone. All defaulted: older
    // callers stating none keep exact-duplicate
    // merging only.
    val slotId: String = "",
    val title: String = "",
    val type: String = "",
    val audioLanguage: String = "",
    val subtitleLanguage: String = "",
    // Full identity string (1.23.38): URL/headers/
    // codec/track signature from the caller.
    val identity: String = ""
)

/** A master-variant quality of the playing stream,
 *  or (slotId stated, 1.23.30) a stated variant of
 *  a details-filled server that resolves only on
 *  its quality tap. */
internal data class ServerVariantQuality(
    val height: Int,
    val selected: Boolean,
    val playingNow: Boolean,
    val detail: String? = null,
    val slotId: String = "",
    val title: String = "",
    // Bandwidth-only stated variant (gate P2): no
    // height stated, bitrate is its identity —
    // shown and selectable by bitrate, never
    // dropped for lacking a height.
    val bitrate: Int = 0,
    // Variant identity for plan dedupe (1.23.37),
    // as on ServerLinkQuality. Defaulted.
    // Stated-ness is its own fact: a manifest
    // variant may carry the playing slot as
    // identity without becoming a stated variant
    // (its tap pins, never resolves). Null keeps
    // the legacy reading: slot stated = stated.
    val stated: Boolean? = null,
    val type: String = "",
    val audioLanguage: String = "",
    val subtitleLanguage: String = "",
    val identity: String = ""
)

internal enum class ServerQualityAction {
    AUTO_VARIANT, VARIANT, AUTO_LINK, LINK,
    STATED_VARIANT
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
    val detail: String? = null,
    // Stated-variant identity (1.23.30): the tap
    // resolves exactly this slot's variant.
    val slotId: String = "",
    val title: String = "",
    // Bandwidth-only row identity (gate P2).
    val bitrate: Int = 0,
    // Carried identity (1.23.37): type and
    // audio/subtitle language as stated, so the
    // row's identity survives planning whole.
    val type: String = "",
    val audioLanguage: String = "",
    val subtitleLanguage: String = "",
    val identity: String = ""
)

/** TV focus claimant on the qualities page: the
 *  selected/playing quality row, else the FIRST
 *  real quality row — never a phantom key from
 *  another page ("quality:now" does not exist
 *  here, so a non-playing server's qualities
 *  claimed nothing and TV focus was lost). */
internal fun serverQualitiesClaimant(
    blockKey: String,
    planned: List<PlannedServerQuality>
): String {
    val row = planned.firstOrNull {
        it.selected || it.playing
    } ?: planned.firstOrNull()
    return row?.let { "srvq:$blockKey:" + it.key }
        ?: "quality:now"
}

/** A scroll-deferred snapshot tick is consumed
 *  only when it actually lands (scroll idle) or
 *  it is the entry fill; consuming it while
 *  scrolling lost the final fill for good. */
internal fun snapshotTickConsumed(
    panelScrollIdle: Boolean,
    entryPending: Boolean
): Boolean = panelScrollIdle || entryPending

/**
 * Quality rows inside one server, flat, show-all:
 * heights descending. Dedupe merges ONLY exact
 * identity duplicates — same action class, slot,
 * height, bitrate, title, detail, type and
 * audio/subtitle language (a stated variant is
 * its own action class; a link and a manifest
 * variant of the same stated identity are the
 * same playable height and merge, winner:
 * playing, then selected, then variant). Rows
 * differing in any identity field all stay.
 * Auto is single: a stated master link always
 * plans exactly one Auto row (AUTO_LINK, plays
 * the master) — beside many heights, beside one
 * height, beside factless rows, or alone; an
 * adaptive manifest master (>=2 variant heights,
 * no master link) gets the one AUTO_VARIANT.
 * Stated variants alone never invent Auto.
 * Factless rows show by stated title, else
 * "Default" — never dropped, never "Not stated".
 * Exactly one Playing marker survives.
 */
internal fun planServerQualities(
    links: List<ServerLinkQuality>,
    variants: List<ServerVariantQuality>
): List<PlannedServerQuality> {
    val masterAuto = links.firstOrNull { it.isMasterAuto }
    // Auto is a real adaptive master only: stated
    // variants of a details-filled server (slotId
    // stated) never invent an Auto row (1.23.30).
    fun ServerVariantQuality.isStated(): Boolean =
        stated ?: slotId.isNotBlank()
    val variantHeights = variants
        .filter { !it.isStated() }
        .map { it.height }
        .filter { it > 0 }.distinct()
    val adaptiveMaster = variantHeights.size >= 2
    // Detail carries the stated title identity
    // when the label cannot: a title that is not
    // just the height/bitrate label itself stays
    // visible in detail, stated once.
    fun identityDetail(
        title: String,
        detail: String?,
        label: String
    ): String? {
        val t = title.trim()
        val redundant = t.isBlank() ||
            t.equals(label, ignoreCase = true) ||
            t.equals(
                label.removeSuffix("p"),
                ignoreCase = true
            )
        return dedupeDetailParts(
            if (redundant) "" else t,
            detail ?: ""
        )
    }
    fun identitySuffix(
        slotId: String,
        title: String,
        type: String,
        audio: String,
        sub: String
    ): String {
        val parts = listOf(
            slotId, title, type, audio, sub
        ).map { it.trim().lowercase() }
        return if (parts.all { it.isBlank() }) {
            ""
        } else {
            ":" + parts.joinToString(":")
        }
    }
    val rows = mutableListOf<PlannedServerQuality>()
    variants.forEach { variant ->
        // Factless variant (no height, no bitrate):
        // shown by its stated title, else plain
        // "Default" — a stated quality is never
        // dropped for lacking facts (1.23.37).
        val bandwidthOnly = variant.height <= 0
        val label = when {
            bandwidthOnly && variant.bitrate > 0 ->
                plainBitrateLabel(variant.bitrate)
                    ?: variant.title.trim()
                        .ifBlank { "Default" }
            bandwidthOnly ->
                variant.title.trim().ifBlank { "Default" }
            else -> "${variant.height}p"
        }
        rows += PlannedServerQuality(
            // Full identity key: distinct rows MUST
            // NOT share a Lazy key (duplicate-key
            // crash); identity-free rows keep the
            // long-standing key shape.
            key = "v:" + variant.slotId + ":" +
                variant.height + ":" + variant.bitrate +
                ":" + variant.title.lowercase() + ":" +
                (variant.detail ?: "").lowercase() +
                identitySuffix(
                    "", "",
                    variant.type,
                    variant.audioLanguage,
                    variant.subtitleLanguage
                ),
            label = label,
            height = variant.height.takeIf { it > 0 },
            action = if (variant.isStated()) {
                ServerQualityAction.STATED_VARIANT
            } else {
                ServerQualityAction.VARIANT
            },
            linkIndex = -1,
            selected = variant.selected,
            playing = variant.playingNow,
            detail = identityDetail(
                variant.title, variant.detail, label
            ),
            slotId = variant.slotId,
            title = variant.title,
            bitrate = variant.bitrate,
            type = variant.type,
            audioLanguage = variant.audioLanguage,
            subtitleLanguage = variant.subtitleLanguage,
            identity = variant.identity
        )
    }
    links.forEach { link ->
        if (link.isMasterAuto) return@forEach
        val h = link.height?.takeIf { it > 0 }
        val label = h?.let { "${it}p" }
            ?: link.title.trim().ifBlank { "Default" }
        rows += PlannedServerQuality(
            key = "link:" + link.linkIndex + ":" +
                (h?.toString() ?: "") + ":" +
                (link.detail ?: "").lowercase() +
                identitySuffix(
                    link.slotId, link.title,
                    link.type, link.audioLanguage,
                    link.subtitleLanguage
                ),
            label = label,
            height = h,
            action = ServerQualityAction.LINK,
            linkIndex = link.linkIndex,
            selected = link.isCurrent,
            playing = link.isCurrent,
            detail = identityDetail(
                link.title, link.detail, label
            ),
            slotId = link.slotId,
            title = link.title,
            type = link.type,
            audioLanguage = link.audioLanguage,
            subtitleLanguage = link.subtitleLanguage,
            identity = link.identity
        )
    }
    // Identity dedupe (1.23.37): only exact
    // identity duplicates merge. Action class
    // keeps a stated variant distinct from the
    // playable link/manifest height beside it;
    // slot/title/detail/type/audio/subtitle keep
    // twins distinct. Link index is NOT identity:
    // two links stating everything the same are
    // one quality, the winner keeps a playable
    // index and the merged selected/playing.
    val deduped = rows
        .groupBy { row ->
            listOf(
                // Stated link, manifest variant and
                // stated variant are distinct choices
                // (1.23.38) — never merged by height.
                row.action.name,
                row.identity.trim().lowercase(),
                row.slotId.trim().lowercase(),
                row.height?.toString() ?: "factless",
                row.bitrate.toString(),
                row.title.trim().lowercase(),
                (row.detail ?: "").lowercase(),
                row.type.trim().lowercase(),
                row.audioLanguage.trim().lowercase(),
                row.subtitleLanguage.trim().lowercase()
            ).joinToString("|")
        }
        .values.map { group ->
            val winner = group.maxWithOrNull(
                compareBy<PlannedServerQuality> {
                    if (it.playing) 2 else 0
                }.thenBy {
                    if (it.selected) 1 else 0
                }.thenBy {
                    when (it.action) {
                        ServerQualityAction.VARIANT -> 2
                        ServerQualityAction.LINK,
                        ServerQualityAction.AUTO_LINK -> 1
                        else -> 0
                    }
                }
            ) ?: group.first()
            winner.copy(
                selected = group.any { it.selected },
                playing = group.any { it.playing },
                bitrate = group.maxOf { it.bitrate }
            )
        }
        // Heights descending, then bandwidth rows
        // by bitrate descending (gate P2), factless
        // title/Default rows last in stated order
        // (stable sort).
        .sortedWith(
            compareByDescending<PlannedServerQuality> {
                it.height ?: 0
            }.thenByDescending { it.bitrate }
                .thenBy {
                    // Playable link first at same height.
                    when (it.action) {
                        ServerQualityAction.LINK,
                        ServerQualityAction.AUTO_LINK -> 0
                        ServerQualityAction.VARIANT -> 1
                        else -> 2
                    }
                }
        )
    // Single Auto (1.23.37): a stated master link
    // is Auto beside one height or factless rows
    // too, not only beside 2+ heights — hiding it
    // hid the adaptive choice itself. It plays
    // the master link; a manual variant pick
    // takes the tick instead (onePlayingMarker).
    val auto = when {
        masterAuto != null -> PlannedServerQuality(
            key = "auto",
            label = "Auto",
            height = null,
            action = ServerQualityAction.AUTO_LINK,
            linkIndex = masterAuto.linkIndex,
            selected = masterAuto.isCurrent &&
                variants.none { it.selected },
            playing = masterAuto.isCurrent &&
                variants.none { it.selected },
            detail = identityDetail(
                masterAuto.title,
                masterAuto.detail,
                "Auto"
            ),
            slotId = masterAuto.slotId,
            title = masterAuto.title,
            type = masterAuto.type,
            audioLanguage = masterAuto.audioLanguage,
            subtitleLanguage =
                masterAuto.subtitleLanguage
        )
        adaptiveMaster -> PlannedServerQuality(
            key = "auto",
            label = "Auto",
            height = null,
            action = ServerQualityAction.AUTO_VARIANT,
            linkIndex = -1,
            selected = variants.none { it.selected },
            playing = variants.none { it.selected } &&
                variants.any { it.playingNow }
        )
        else -> null
    }
    return onePlayingMarker(
        listOfNotNull(auto) + deduped
    )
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
    // Width RANGES, not exact widths: cropped /
    // anamorphic masters (3824, 1912, 1272, 848,
    // 640-ish) still state their height class.
    val inferred = trackWidths.mapNotNull { width ->
        when (width) {
            in 3820..3860 -> 2160
            in 1900..1940 -> 1080
            in 1260..1300 -> 720
            in 840..864 -> 480
            in 620..660 -> 360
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
            if (parts.size >= 8) break
        }
        if (parts.size >= 8) break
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
    // ONE tick owner (1.23.29): the playing winner
    // (else the selected row) keeps the only tick;
    // every non-winner loses BOTH selected and
    // playing, so selected||playing can never draw
    // two ticks in one list.
    val winner = rows.indexOfFirst {
        it.selected && it.playing
    }.takeIf { it >= 0 }
        ?: rows.indexOfFirst { it.playing }
            .takeIf { it >= 0 }
        ?: rows.indexOfFirst { it.selected }
    if (winner < 0) return rows
    return rows.mapIndexed { i, row ->
        if (i == winner) row
        else row.copy(selected = false, playing = false)
    }
}

/** One tick owner for a flat option list: index of
 *  the only row that may tick, or -1. Playing wins
 *  over selected; first winner only. Pure. */
internal fun oneTickIndex(
    selected: List<Boolean>,
    playing: List<Boolean> = emptyList()
): Int {
    val both = selected.indices.firstOrNull {
        selected[it] && playing.getOrElse(it) { false }
    }
    if (both != null) return both
    val play = playing.indexOfFirst { it }
    if (play >= 0) return play
    return selected.indexOfFirst { it }
}

/** Subtitle tick owner (1.23.29): Auto mode ticks
 *  Auto only (the playing language row does not
 *  also tick); Off ticks Off only; a manual pick
 *  ticks that language row only. Returns
 *  "auto" / "off" / the option index as string. */
internal fun subtitleTickOwner(
    mode: String,
    manualPick: Boolean,
    selectedOptionIndex: Int
): String = when {
    mode == "off" -> "off"
    manualPick && selectedOptionIndex >= 0 ->
        "option:$selectedOptionIndex"
    else -> "auto"
}

/** Dedupe ready/pending/dropped by slotId
 *  (1.23.29): ready > failed > pending for the
 *  SAME slotId; distinct slotIds (twins with the
 *  same name) are all kept; slotless rows keep
 *  their own identity and are never merged by
 *  name here. Returns (pendingKept, droppedKept)
 *  as indices into the given lists. Pure. */
internal fun dedupeSlotIndices(
    readySlotIds: Collection<String>,
    pending: List<Pair<String, Boolean>>,
    droppedSlotIds: List<String>
): Pair<List<Int>, List<Int>> {
    val ready = readySlotIds
        .map { it.trim() }.filter { it.isNotBlank() }
        .toSet()
    // Failed beats pending for one slot: keep the
    // first failed occurrence, else first pending.
    val winnerBySlot = mutableMapOf<String, Int>()
    pending.forEachIndexed { i, (slot, failed) ->
        val s = slot.trim()
        if (s.isBlank() || s in ready) return@forEachIndexed
        val cur = winnerBySlot[s]
        if (cur == null ||
            (failed && !pending[cur].second)
        ) {
            winnerBySlot[s] = i
        }
    }
    val pendingKept = pending.indices.filter { i ->
        val s = pending[i].first.trim()
        s.isBlank() || winnerBySlot[s] == i
    }
    val keptPendingSlots = pendingKept
        .map { pending[it].first.trim() }
        .filter { it.isNotBlank() }.toSet()
    val seenDropped = mutableSetOf<String>()
    val droppedKept = droppedSlotIds.indices.filter { i ->
        val s = droppedSlotIds[i].trim()
        s.isBlank() ||
            (s !in ready && s !in keptPendingSlots &&
                seenDropped.add(s))
    }
    return pendingKept to droppedKept
}

private val QUALITY_LANGUAGES = listOf(
    "English", "Hindi", "Japanese", "Korean",
    "Chinese", "Spanish", "Portuguese", "French",
    "German", "Italian", "Russian", "Arabic",
    "Tamil", "Telugu", "Malayalam", "Bengali",
    "Marathi", "Punjabi", "Urdu", "Kannada",
    "Gujarati", "Odia", "Assamese", "Nepali",
    "Sinhala", "Filipino", "Turkish", "Polish",
    "Dutch", "Persian", "Malay",
    "Thai", "Vietnamese", "Indonesian"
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
    val order = listOf("dub", "sub", "soft", "hard")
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
 *  user refresh (Load all) appends new rows and
 *  updates an existing slot's content in place
 *  when it fails/fills — shown rows keep place,
 *  never a continuous whole-list replacement. */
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
    current.isEmpty && !fresh.isEmpty -> fresh
    explicitRefresh -> appendQualitySnapshot(current, fresh)
    else -> current
}

/** Snapshot merge on an explicit refresh tick:
 *  existing rows keep their exact place, but an
 *  existing slot's CONTENT updates in place when
 *  it fails or fills (gate P1-1) — a pending slot
 *  that failed shows failed with its reason, a
 *  slot that filled leaves pending/dropped for
 *  its ready row (same fixed-slot key), and a
 *  dropped slot that answered leaves dropped.
 *  Only genuinely new slots append; a slot absent
 *  from every fresh list keeps its shown row
 *  (fresh may be a partial union, never a reason
 *  to ghost-delete a server). */
internal fun appendQualitySnapshot(
    current: QualityPanelSnapshot,
    fresh: QualityPanelSnapshot
): QualityPanelSnapshot {
    fun readyKey(
        row: StreamEngine.QualityPanelRow
    ): String = row.slotId.trim().ifBlank {
        StreamEngine.qualityContentId(row)
    } + "|h:" + (row.resolution ?: 0) +
        "|" + StreamEngine.qualityContentId(row)
    fun droppedKey(
        names: List<String>,
        slotIds: List<String>,
        i: Int
    ): String = slotIds.getOrElse(i) { "" }.trim()
        .ifBlank {
            "name:" + names.getOrElse(i) { "" }
                .trim().lowercase()
        }
    val freshReadyByKey =
        fresh.rows.associateBy(::readyKey)
    val freshReadySlots = fresh.rows
        .map { it.slotId.trim() }
        .filter { it.isNotBlank() }.toSet()
    val freshPendingById = fresh.pending
        .associateBy { pendingRowIdentity(it) }
    val freshDroppedSlots = fresh.droppedSlotIds
        .map { it.trim() }
        .filter { it.isNotBlank() }.toSet()
    // Ready rows: same slot+link updates in place
    // (detail/resolution as evidence lands), new
    // links append in fresh order.
    val readyKeys = current.rows.map(::readyKey).toSet()
    val mergedRows = current.rows.map { row ->
        freshReadyByKey[readyKey(row)] ?: row
    } + fresh.rows.filter {
        readyKey(it) !in readyKeys
    }
    // Pending rows: the fresh state of the SAME
    // slot replaces the shown row in place (untried
    // -> failed/ready-candidate with its verdict);
    // a slot fresh now carries only as ready or
    // dropped has moved state, so its stale pending
    // twin leaves instead of reading untried forever
    // beside the truth. Deferred variants keep a
    // fresh pending row, so they stay.
    val pendingKeys = current.pending
        .map { pendingRowIdentity(it) }.toSet()
    val mergedPending = current.pending.mapNotNull { row ->
        val freshRow =
            freshPendingById[pendingRowIdentity(row)]
        when {
            freshRow != null -> freshRow
            row.slotId.isNotBlank() &&
                (row.slotId.trim() in freshReadySlots ||
                    row.slotId.trim() in
                    freshDroppedSlots) -> null
            else -> row
        }
    } + fresh.pending.filter {
        pendingRowIdentity(it) !in pendingKeys
    }
    val mergedPendingSlots = mergedPending
        .map { it.slotId.trim() }
        .filter { it.isNotBlank() }.toSet()
    // Dropped rows: name updates in place by slot;
    // a slot that answered (ready in fresh, no
    // longer dropped there) leaves dropped; a
    // dropped twin of a shown pending/ready slot
    // is the same server once, never a second row.
    val freshDroppedByKey = fresh.droppedNames.indices
        .associateBy { i ->
            droppedKey(
                fresh.droppedNames,
                fresh.droppedSlotIds, i
            )
        }
    val keptDropped = current.droppedNames.indices
        .filter { i ->
            val slot = current.droppedSlotIds
                .getOrElse(i) { "" }.trim()
            slot.isBlank() ||
                (slot !in freshReadySlots &&
                    slot !in mergedPendingSlots)
        }
    val droppedKeys = current.droppedNames.indices
        .map { i ->
            droppedKey(
                current.droppedNames,
                current.droppedSlotIds, i
            )
        }.toSet()
    val newDropped = fresh.droppedNames.indices
        .filter { i ->
            val slot = fresh.droppedSlotIds
                .getOrElse(i) { "" }.trim()
            droppedKey(
                fresh.droppedNames,
                fresh.droppedSlotIds, i
            ) !in droppedKeys &&
                (slot.isBlank() ||
                    (slot !in freshReadySlots &&
                        slot !in mergedPendingSlots))
        }
    return QualityPanelSnapshot(
        rows = mergedRows,
        pending = mergedPending,
        droppedNames = keptDropped.map { i ->
            freshDroppedByKey[
                droppedKey(
                    current.droppedNames,
                    current.droppedSlotIds, i
                )
            ]?.let { fresh.droppedNames[it] }
                ?: current.droppedNames[i]
        } + newDropped.map { fresh.droppedNames[it] },
        droppedSlotIds = keptDropped.map {
            current.droppedSlotIds.getOrElse(it) { "" }
        } + newDropped.map {
            fresh.droppedSlotIds.getOrElse(it) { "" }
        },
        // Fresh reason wins for the same server; a
        // reason for a row fresh no longer carries
        // stays with its shown row.
        droppedReasons = current.droppedReasons +
            fresh.droppedReasons
    )
}

/** Quality pages: ONE list at a time. The server
 *  list is the landing page (no mandatory type
 *  gate); qualities and the type filter are pages
 *  Back returns from to the server list. CHOICES /
 *  SERVERS stay as legacy aliases of TYPE_FILTER /
 *  SERVER_LIST for older callers. */
internal enum class QualityPage {
    SERVER_LIST, SERVER_QUALITIES, TYPE_FILTER
}

internal enum class QualityStage {
    SERVER_LIST, SERVER_QUALITIES, TYPE_FILTER,
    CHOICES, SERVERS
}

internal fun QualityStage.toPage(): QualityPage =
    when (this) {
        QualityStage.SERVER_QUALITIES ->
            QualityPage.SERVER_QUALITIES
        QualityStage.TYPE_FILTER, QualityStage.CHOICES ->
            QualityPage.TYPE_FILTER
        else -> QualityPage.SERVER_LIST
    }

/** Back inside Quality: qualities/filter return to
 *  the server list (focus restored to the row that
 *  opened them); the server list leaves Quality. */
internal fun qualityBackAction(
    stage: QualityStage,
    expanded: Boolean = false
): String = when {
    expanded ||
        stage.toPage() == QualityPage.SERVER_QUALITIES ->
        "serverList"
    stage.toPage() == QualityPage.TYPE_FILTER ->
        "serverList"
    else -> "leave"
}

internal fun qualityBackAction(
    page: QualityPage
): String = if (page == QualityPage.SERVER_LIST) {
    "leave"
} else {
    "serverList"
}

/** Server-list accounting: every listed row is
 *  exactly one of ready / not tried / failed /
 *  playing, and playing is at most one. */
internal data class ServerAccounting(
    val ready: Int,
    val notTried: Int,
    val failed: Int,
    val playing: Int
) {
    val listed: Int get() =
        ready + notTried + failed + playing
}

internal fun serverAccounting(
    readyServers: Int,
    notTried: Int,
    failed: Int,
    playing: Boolean
): ServerAccounting {
    val playingCount = if (playing) 1 else 0
    return ServerAccounting(
        ready = (readyServers - playingCount)
            .coerceAtLeast(0),
        notTried = notTried.coerceAtLeast(0),
        failed = failed.coerceAtLeast(0),
        playing = playingCount
    )
}

/** Type filter row shows only when it can help:
 *  at least two known types and under half the
 *  servers untyped. Never a "Not stated" bucket. */
internal fun showTypeFilter(types: List<String>): Boolean {
    if (types.isEmpty()) return false
    val known = types.filter { it.isNotBlank() }
    return known.distinct().size >= 2 &&
        known.size * 2 > types.size
}

/** Dropped rows already carried by a pending row
 *  (same slotId) are the same server once; slotless
 *  dropped rows keep their name identity. Returns
 *  indices into [droppedSlotIds] to keep. */
internal fun dedupeDroppedIndices(
    droppedSlotIds: List<String>,
    pendingSlotIds: Collection<String>
): List<Int> {
    val pending = pendingSlotIds
        .filter { it.isNotBlank() }.toSet()
    val seen = mutableSetOf<String>()
    return droppedSlotIds.indices.filter { i ->
        val slot = droppedSlotIds[i].trim()
        slot.isBlank() ||
            (slot !in pending && seen.add(slot))
    }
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

/** Subtitle pages: one list at a time, Back
 *  returns to MAIN with focus on the opening row. */
internal enum class SubtitleSubPage {
    MAIN, DONOR_PICK, SYNC, STYLE, SIZE, POSITION, COLOR
}

/** Load-all must stop on a rate limit: hammering a
 *  429 gets the app banned (owner rule). */
internal fun loadAllRateLimited(
    pending:
        List<com.xanyme.app.data.ExtensionBridge.PendingServerRow>
): Boolean = pending.any {
    it.verdict.httpStatus == 429
}

/**
 * Panel-local Back ladder bridge. The TV root
 * preview key handler (PlayerRootBox) runs before
 * focused-node dispatch and before any BackHandler,
 * so without this it consumed every Back and the
 * screen closed the whole panel, bypassing the
 * panel's subpage ladder (qualities/filter ->
 * server list, subtitle/audio/expanded subpage ->
 * its group, group -> list). The open settings
 * panel registers its one-step-back handler here;
 * the root preview asks it first and only falls
 * through to the screen's close-the-panel Back when
 * the handler reports the panel is already at its
 * top level (returns false). A stack, newest last,
 * so a re-registered panel never leaves a stale
 * handler behind; main-thread only (key dispatch
 * and composition both run there).
 */
internal object PlayerPanelBackLadder {
    private val handlers = mutableListOf<() -> Boolean>()

    /** Register [handler]; returns its unregister. */
    fun register(handler: () -> Boolean): () -> Unit {
        handlers += handler
        return { handlers.remove(handler) }
    }

    /** Step one page back inside the panel. True =
     *  stepped (consume the press); false = no panel
     *  open or already top level (caller closes). */
    fun stepBack(): Boolean =
        handlers.lastOrNull()?.invoke() == true
}
