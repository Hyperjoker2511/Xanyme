package com.xanyme.app.data

import android.content.Context

/**
 * Step 2 quality/server/subtitle engine (1.23.2).
 *
 * Pure decisions live here so they can be contract-tested
 * without a device. Three kinds of knowledge are kept apart
 * and each has exactly one writer:
 *  - source fact: what the extension itself stated
 *    (title, preferred flag, bitrate, tracks, timestamps);
 *  - app guess: what the app inferred from those words
 *    (type/language classification) — never dressed as fact;
 *  - playback proof: what actually played/produced cues.
 * A later writer never overwrites an earlier kind.
 */
object StreamEngine {

    // ---- Tunable timing (UNPROVEN numbers, owner soak owed).
    // One deadline clock governs extraction; every leg is a
    // share of the same clock, never a fresh nested budget.
    // 1.23.29: auto walk shortened (AniSnatch 43s
    // spinner): list 8 + first 12 + later 10 inside
    // a ~35s total; slow servers cut to pending
    // sooner. A hand-tapped server keeps its full
    // manual budget (StreamWalkPolicy manual pending).
    // 1.23.32: first source attempt bound 20s (owner tap)
    // (was 35s; AniSnatch spinner 55s with
    // failover). No extra website load: same
    // candidates, shorter caps, rest stay
    // tappable pending, then switch source.
    const val MANUAL_DEADLINE_MS = 20_000L
    const val BACKGROUND_DEADLINE_MS = 24_000L
    const val FIRST_HOSTER_CAP_MS = 12_000L
    const val LATER_HOSTER_CAP_MS = 10_000L
    const val STILL_LOADING_MS = 8_000L
    // Hedging is deleted (tap-to-load, serial only):
    // these stay as named zeroes so no caller can
    // re-arm a parallel road from a constant.
    const val HEDGE_DELAY_MS = 0L
    const val HEDGE_MAX_CONCURRENT = 0

    /** Serial fallback: flip to true to revert hedging
     *  without touching the walk. Persisted override below. */
    const val SERIAL_FALLBACK_DEFAULT = true
    const val PREFS_FILE = "stream_engine_v1"
    const val KEY_VERSION = "version"
    const val KEY_SERIAL_FALLBACK = "serial_fallback"
    const val KEY_PRIORITY_ORDER = "priority_order_v1"
    const val STORE_VERSION = 1

    fun serialFallback(context: Context): Boolean =
        context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
            .getBoolean(KEY_SERIAL_FALLBACK, SERIAL_FALLBACK_DEFAULT)

    // ---- Evidence model ------------------------------------
    enum class EvidenceKind { SOURCE_FACT, APP_GUESS, PLAYBACK_PROOF }

    data class StreamEvidence(
        val sourceFact: String = "",
        val appGuess: String = "",
        val playbackProof: String = ""
    ) {
        /** One writer per field: a guess can never replace a
         *  fact, proof can never rewrite either. First
         *  non-blank write of each kind wins. */
        fun write(kind: EvidenceKind, value: String): StreamEvidence {
            if (value.isBlank()) return this
            return when (kind) {
                EvidenceKind.SOURCE_FACT ->
                    if (sourceFact.isBlank()) copy(sourceFact = value) else this
                EvidenceKind.APP_GUESS ->
                    if (appGuess.isBlank()) copy(appGuess = value) else this
                EvidenceKind.PLAYBACK_PROOF ->
                    if (playbackProof.isBlank()) copy(playbackProof = value) else this
            }
        }
        /** Honest display word: proof > fact > guess. */
        fun display(): String = playbackProof.ifBlank {
            sourceFact.ifBlank { appGuess }
        }
        fun isProven(): Boolean = playbackProof.isNotBlank()
    }

    // ---- Locked Quality section ----------------------------
    /** Union-only Quality rows (server-vanish fix): rows
     *  already shown NEVER shrink, move or vanish when a
     *  later extraction lands; a row already present is
     *  refreshed in place, and every newly extracted
     *  server is APPENDED so it is visible in the same
     *  open panel (the panel re-sorts into its sections;
     *  nothing extracted is hidden until a reopen). */
    class LockedQualitySection<T>(initial: List<T>, private val idOf: (T) -> String) {
        private var rows: List<T> = initial.distinctBy(idOf)
        private var badges: Map<String, String> = emptyMap()
        val rowIds: List<String> get() = rows.map(idOf)
        val rowCount: Int get() = rows.size
        fun current(): List<T> = rows
        fun badgeFor(id: String): String? = badges[id]
        /** Union merge: existing ids keep their place
         *  (content refreshed), new ids append in
         *  discovery order, missing ids are kept. The
         *  row count can only grow. */
        fun onLaterDiscovery(discovered: List<T>, newBadges: Map<String, String>): List<T> {
            val byId = discovered.associateBy(idOf)
            val merged = rows.map { byId[idOf(it)] ?: it }.toMutableList()
            val known = merged.map(idOf).toMutableSet()
            for (row in discovered) {
                if (known.add(idOf(row))) merged += row
            }
            rows = merged
            badges = badges + newBadges
            return rows
        }
        /** Reopen is union too: a fresh list never
         *  shrinks what the viewer already saw for
         *  this episode. */
        fun reopen(fresh: List<T>) {
            onLaterDiscovery(fresh, emptyMap())
        }
    }

    // ---- One deadline clock --------------------------------
    class DeadlineClock(
        val totalMs: Long,
        private val startedAtMs: Long,
        private val nowMs: () -> Long = { System.currentTimeMillis() }
    ) {
        fun elapsedMs(): Long = (nowMs() - startedAtMs).coerceAtLeast(0L)
        fun remainingMs(): Long = (totalMs - elapsedMs()).coerceAtLeast(0L)
        fun expired(): Boolean = remainingMs() <= 0L
        fun stillLoading(): Boolean = elapsedMs() >= STILL_LOADING_MS
        /** A leg gets its cap or what the one clock still
         *  holds, whichever is smaller — never more. */
        fun legMs(capMs: Long): Long = minOf(capMs, remainingMs())
        fun hosterCapMs(index: Int): Long =
            legMs(if (index == 0) FIRST_HOSTER_CAP_MS else LATER_HOSTER_CAP_MS)
    }

    // ---- Guarded hedging -----------------------------------
    data class HedgeInput(
        val manual: Boolean,
        val concurrent: Int,
        val sameSide: Boolean,
        val independentHosts: Boolean,
        val recent429: Boolean,
        val serialFallback: Boolean
    )
    /** Never: unselected servers are not opened in
     *  parallel or background, hedged or otherwise.
     *  The walk is serial, first playable exits, and
     *  only an explicit Load-all asks the rest —
     *  serially. Kept as a named door so no caller
     *  re-invents the hedge decision. */
    fun canHedge(input: HedgeInput): Boolean = false

    enum class HedgeEvent { WINNER, RATE_LIMITED, FAILED }
    /** ANY 429 is a hard stop: cancel the hedge, strike the
     *  breaker, no retry and no Unlock hammering. */
    fun hedgeAction(event: HedgeEvent): String = when (event) {
        HedgeEvent.RATE_LIMITED -> "breaker+stop"
        HedgeEvent.WINNER -> "play"
        HedgeEvent.FAILED -> "continue-serial"
    }

    // ---- Honest language classification --------------------
    /** Regional Indian languages are first-class, beside
     *  the other languages sources state. Names only from
     *  this table or a real ISO code — never invented. */
    val LANGUAGE_NAMES: Map<String, String> = mapOf(
        "hindi" to "Hindi", "hin" to "Hindi", "hi" to "Hindi",
        "tamil" to "Tamil", "tam" to "Tamil", "ta" to "Tamil",
        "telugu" to "Telugu", "tel" to "Telugu", "te" to "Telugu",
        "malayalam" to "Malayalam", "mal" to "Malayalam", "ml" to "Malayalam",
        "kannada" to "Kannada", "kan" to "Kannada", "kn" to "Kannada",
        "bengali" to "Bengali", "ben" to "Bengali", "bn" to "Bengali",
        "bangla" to "Bengali",
        "marathi" to "Marathi", "mar" to "Marathi", "mr" to "Marathi",
        "punjabi" to "Punjabi", "pan" to "Punjabi", "pa" to "Punjabi",
        "urdu" to "Urdu", "urd" to "Urdu", "ur" to "Urdu",
        "gujarati" to "Gujarati", "guj" to "Gujarati", "gu" to "Gujarati",
        "odia" to "Odia", "oriya" to "Odia", "ori" to "Odia", "or" to "Odia",
        "assamese" to "Assamese", "asm" to "Assamese", "as" to "Assamese",
        "english" to "English", "eng" to "English", "en" to "English",
        "japanese" to "Japanese", "jpn" to "Japanese", "ja" to "Japanese",
        "korean" to "Korean", "kor" to "Korean", "ko" to "Korean",
        "chinese" to "Chinese", "zho" to "Chinese", "chi" to "Chinese",
        "zh" to "Chinese", "mandarin" to "Mandarin",
        "cantonese" to "Cantonese",
        "spanish" to "Spanish", "spa" to "Spanish", "es" to "Spanish",
        "portuguese" to "Portuguese", "por" to "Portuguese", "pt" to "Portuguese",
        "french" to "French", "fra" to "French", "fr" to "French",
        "german" to "German", "deu" to "German", "de" to "German",
        "italian" to "Italian", "ita" to "Italian", "it" to "Italian",
        "russian" to "Russian", "rus" to "Russian", "ru" to "Russian",
        "arabic" to "Arabic", "ara" to "Arabic", "ar" to "Arabic",
        "indonesian" to "Indonesian", "ind" to "Indonesian", "id" to "Indonesian",
        "thai" to "Thai", "tha" to "Thai", "th" to "Thai",
        "vietnamese" to "Vietnamese", "vie" to "Vietnamese", "vi" to "Vietnamese",
        "filipino" to "Filipino", "tagalog" to "Filipino",
        "fil" to "Filipino", "tl" to "Filipino",
        "turkish" to "Turkish", "tur" to "Turkish", "tr" to "Turkish",
        "polish" to "Polish", "pol" to "Polish", "pl" to "Polish",
        "dutch" to "Dutch", "nld" to "Dutch", "nl" to "Dutch",
        "swedish" to "Swedish", "swe" to "Swedish", "sv" to "Swedish",
        "danish" to "Danish", "dan" to "Danish", "da" to "Danish",
        "norwegian" to "Norwegian", "nor" to "Norwegian", "no" to "Norwegian",
        "finnish" to "Finnish", "fin" to "Finnish", "fi" to "Finnish",
        "czech" to "Czech", "ces" to "Czech", "cs" to "Czech",
        "hungarian" to "Hungarian", "hun" to "Hungarian", "hu" to "Hungarian",
        "romanian" to "Romanian", "ron" to "Romanian", "ro" to "Romanian",
        "ukrainian" to "Ukrainian", "ukr" to "Ukrainian", "uk" to "Ukrainian",
        "greek" to "Greek", "ell" to "Greek", "el" to "Greek",
        "hebrew" to "Hebrew", "heb" to "Hebrew", "he" to "Hebrew",
        "persian" to "Persian", "fas" to "Persian", "fa" to "Persian",
        "malay" to "Malay", "msa" to "Malay", "ms" to "Malay",
        "burmese" to "Burmese", "mya" to "Burmese", "my" to "Burmese",
        "khmer" to "Khmer", "khm" to "Khmer", "km" to "Khmer",
        "sinhala" to "Sinhala", "sin" to "Sinhala", "si" to "Sinhala",
        "nepali" to "Nepali", "nep" to "Nepali", "ne" to "Nepali",
        "pashto" to "Pashto", "pus" to "Pashto", "ps" to "Pashto",
        "swahili" to "Swahili", "swa" to "Swahili", "sw" to "Swahili",
        "brazilian" to "Portuguese", "latino" to "Spanish",
        "castilian" to "Spanish"
    )

    data class LanguageReading(
        val language: String?,
        val hearingImpaired: Boolean,
        val rawLabel: String
    )

    /**
     * "HI" means Hindi only when no other language is named;
     * beside another language ("English HI", "en [HI]") it is
     * hearing-impaired/SDH. Unknown words stay raw — a
     * language is never invented from an arbitrary word.
     */
    fun classifyLanguage(raw: String?): LanguageReading {
        val original = raw?.trim().orEmpty()
        if (original.isEmpty()) return LanguageReading(null, false, original)
        val lower = original.lowercase()
        if (lower in setOf("und", "cc", "closed captions", "closed caption", "default")) {
            return LanguageReading(null, lower.startsWith("cc") || "caption" in lower, original)
        }
        val tokens = lower.split(Regex("[^a-z]+")).filter { it.isNotEmpty() }
        val sdhWords = setOf("sdh", "hearing", "impaired", "captions", "caption")
        var hearing = tokens.any { it in sdhWords }
        // Named languages by position, HI handled specially.
        val named = tokens.mapNotNull { token ->
            if (token == "hi") null else LANGUAGE_NAMES[token]
        }
        val hasHi = "hi" in tokens
        val language = when {
            named.isNotEmpty() -> named.first()
            hasHi -> "Hindi"
            else -> isoLanguage(tokens.firstOrNull())
        }
        if (hasHi && named.isNotEmpty() && named.first() != "Hindi") {
            hearing = true
        }
        return LanguageReading(language, hearing, original)
    }

    private fun isoLanguage(primary: String?): String? {
        if (primary.isNullOrBlank() || primary.length !in 2..3) return null
        val known = java.util.Locale.getISOLanguages().toSet() +
            java.util.Locale.getISOCountries().let { emptySet<String>() }
        // 2-letter ISO 639-1 only via Locale; 3-letter must be
        // in our table (handled above) so "xyz"/"vid" invent nothing.
        if (primary.length == 2 && primary in known) {
            val display = java.util.Locale.forLanguageTag(primary)
                .getDisplayLanguage(java.util.Locale.ENGLISH)
            if (display.isNotBlank() && !display.equals(primary, true)) {
                return display.replaceFirstChar { it.uppercase() }
            }
        }
        return null
    }

    fun canonicalLanguage(raw: String?): String? =
        classifyLanguage(raw).language

    // ---- Deterministic track engine ------------------------
    /** All separate tracks ride unconditionally; selection
     *  is preferred language, else first real track. No
     *  classification gate decides whether sound exists. */
    fun <T> selectAudioIndex(
        tracks: List<T>,
        preferredLanguage: String,
        languageOf: (T) -> String
    ): Int {
        if (tracks.isEmpty()) return -1
        if (preferredLanguage.isNotBlank()) {
            val hit = tracks.indexOfFirst {
                canonicalLanguage(languageOf(it))
                    ?.equals(preferredLanguage, true) == true ||
                    languageOf(it).contains(preferredLanguage, true)
            }
            if (hit >= 0) return hit
        }
        return 0
    }

    /** Borrowed-subtitle headers: allowlist only. Cookies and
     *  auth never cross to a donor/recipient. */
    val BORROWED_HEADER_ALLOWLIST = setOf(
        "referer", "origin", "user-agent", "accept", "accept-language"
    )
    fun borrowedHeaders(headers: Map<String, String>): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for ((name, value) in headers) {
            if (name.lowercase() in BORROWED_HEADER_ALLOWLIST) {
                // Case-insensitive last-wins, one entry per name.
                out.keys.firstOrNull { it.equals(name, true) }
                    ?.let { out.remove(it) }
                out[name] = value
            }
        }
        return out
    }

    /** Case-insensitive header dedupe, last value wins. */
    fun dedupeHeaders(pairs: List<Pair<String, String>>): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for ((name, value) in pairs) {
            out.keys.firstOrNull { it.equals(name, true) }
                ?.let { out.remove(it) }
            out[name] = value
        }
        return out
    }

    enum class SideDecision { KEEP_SIDE, KEEP_SIDE_OFFER_CHOICE, SWITCH }
    /** No silent Sub<->Dub switch: if the wanted side is
     *  missing next episode, keep the current side and let
     *  the viewer choose — never switch behind their back. */
    fun sideDecision(wantedSide: String, availableSides: Set<String>): SideDecision =
        if (wantedSide.isBlank() || wantedSide in availableSides) {
            SideDecision.KEEP_SIDE
        } else {
            SideDecision.KEEP_SIDE_OFFER_CHOICE
        }

    /** Quality intent stays on the same side. */
    fun qualityIntentAllowed(intentSide: String, candidateSide: String): Boolean =
        intentSide.isBlank() || candidateSide.isBlank() ||
            sideOf(intentSide).isBlank() ||
            sideOf(candidateSide).isBlank() ||
            sideOf(intentSide) == sideOf(candidateSide)
    /** Sub side (hard/soft/generic sub) vs Dub side.
     *  A dual Sub&Dub ("multi") is NEUTRAL — it carries
     *  both sides, so no gate may skip it for either
     *  viewer and no intent check may block it. */
    fun sideOf(type: String): String = when (type.lowercase()) {
        "dub" -> "dub"
        "hard", "soft", "sub" -> "sub"
        else -> ""
    }

    // ---- Priority order (drag / D-pad reorder) -------------
    val DEFAULT_PRIORITY =
        listOf("hard", "soft", "sub", "dub")
    fun encodePriority(order: List<String>): String =
        "v$STORE_VERSION:" + order.filter { it in DEFAULT_PRIORITY }
            .distinct().joinToString(",")
    fun decodePriority(raw: String?): List<String> {
        val body = raw?.substringAfter(":", "")?.takeIf {
            raw.startsWith("v$STORE_VERSION:")
        } ?: return DEFAULT_PRIORITY
        val parsed = body.split(",").filter { it in DEFAULT_PRIORITY }.distinct()
        // Missing types (a stored order from before
        // generic "sub" was first-class) slot into
        // their canonical place — sub before dub,
        // never appended behind it.
        val missing = DEFAULT_PRIORITY.filter { it !in parsed }
        if (missing.isEmpty()) return parsed
        val out = parsed.toMutableList()
        for (type in missing) {
            val canonical = DEFAULT_PRIORITY.indexOf(type)
            val at = out.indexOfFirst {
                DEFAULT_PRIORITY.indexOf(it) > canonical
            }
            if (at < 0) out += type else out.add(at, type)
        }
        return out
    }
    fun movePriority(order: List<String>, index: Int, delta: Int): List<String> {
        val target = index + delta
        if (index !in order.indices || target !in order.indices) return order
        val out = order.toMutableList()
        val item = out.removeAt(index)
        out.add(target, item)
        return out
    }
    fun priorityRank(type: String, order: List<String>): Int {
        val idx = order.indexOf(type.lowercase())
        return if (idx >= 0) idx else order.size
    }
    fun storedPriority(context: Context): List<String> =
        decodePriority(
            context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
                .getString(KEY_PRIORITY_ORDER, null)
        )
    fun storePriority(context: Context, order: List<String>) {
        context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_VERSION, STORE_VERSION)
            .putString(KEY_PRIORITY_ORDER, encodePriority(order))
            .apply()
        // Keep the existing preferred-type setting in sync:
        // first in the order is the preferred type.
        order.firstOrNull()?.let { PlaybackSettings.setPreferredSubType(context, it) }
    }

    // ---- Typed panels --------------------------------------
    /** One Quality row as typed data — no parallel string
     *  lists crossing into the panel. Server name appears
     *  once per group (see [serverNameOnce]). */
    data class QualityPanelRow(
        val label: String,
        val group: String = "",
        val detail: String = "",
        val server: String = "",
        // Plain row language (audio when known, else the
        // title language): rows state it themselves, so
        // same-server Japanese/English choices never read
        // as bare identical resolutions. "" = not stated.
        val language: String = "",
        val resolution: Int? = null,
        val linkIndex: Int = -1,
        val badge: String = "",
        // Stable content identity (1.23.16, row 632):
        // type+server+resolution+language sets+host of
        // the link itself — never linkIndex (shifts as
        // the union grows), label, detail or badge
        // (mutable as evidence lands).
        val stableKey: String = "",
        // Server name with its language word removed:
        // the grouping base that keeps one server's
        // Japanese/English rows in ONE contiguous block.
        val serverBase: String = "",
        // Master+pin Auto row (1.23.22): the row is
        // the expanded master's Auto choice, so the
        // Server tab plans it as the Auto row itself
        // instead of a height-less link row beside a
        // synthetic Auto.
        val isMasterAuto: Boolean = false,
        // Exact pending slot this row names (tap-to-load
        // / deferred-variant identity): the row tap
        // extracts/resolves THIS slot, never a
        // same-named twin. "" = no slot stated.
        val slotId: String = ""
    )

    /** Stable identity of one Quality row. */
    fun qualityContentId(row: QualityPanelRow): String =
        row.stableKey.trim().lowercase().ifBlank {
            listOf(
                row.group, row.serverBase.ifBlank { row.server },
                row.language,
                row.resolution?.toString() ?: row.label
            ).joinToString("|") {
                it.trim().lowercase()
            }
        }

    /** Type section of a Quality group label, from
     *  WHOLE WORDS only: a generic "Sub" is its own
     *  first-class section (never "Type not stated",
     *  never behind Dub), bare "Soft" / "Hard" state
     *  their type, and a dual Sub&Dub group is
     *  "multi" (neutral — it carries both sides).
     *  Substring traps state nothing: "Dubai",
     *  "Hardcore", "Softly" and "Subaru" are unknown.
     *  Language words in the group never split one
     *  server's rows across sections. */
    fun qualitySectionOf(group: String): String {
        val tokens = group.lowercase()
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
        // Both sides stated: multi/neutral, never
        // whichever word happened to match first.
        if (dub && (hard || soft || sub)) return "multi"
        return when {
            hard -> "hard"
            soft -> "soft"
            sub -> "sub"
            dub -> "dub"
            "multi" in tokenSet -> "multi"
            else -> "unknown"
        }
    }

    fun qualitySectionLabel(section: String): String =
        when (section) {
            "hard" -> "Hard sub"
            "soft" -> "Soft sub"
            "sub" -> "Sub"
            "dub" -> "Dub"
            "multi" -> "Sub & Dub"
            else -> "Type not stated"
        }

    /** Canonical Quality sections, pre-created in this
     *  order (fresh-review P1): a late Dub arrival lands
     *  in the Dub section even when the panel opened with
     *  only Hard rows — arrivals never fragment into a
     *  second Sub/Dub section at the bottom. The viewer's
     *  preferred type may lead (panel passes its order);
     *  the rest keep canonical order, Unknown last. */
    val QUALITY_SECTION_ORDER = listOf(
        "hard", "soft", "sub", "dub", "multi", "unknown"
    )

    fun qualitySectionOrder(preferredType: String): List<String> {
        val pref = preferredType.lowercase()
            .takeIf { it in QUALITY_SECTION_ORDER }
            ?: return QUALITY_SECTION_ORDER
        return listOf(pref) +
            QUALITY_SECTION_ORDER.filter { it != pref }
    }

    /**
     * Frozen visible Quality order (1.23.16 row 632,
     * section-clean fresh-review P1): sections are
     * pre-created in [sectionOrder]; rows already on
     * screen NEVER move or re-sort within their section
     * when a drain arrival lands. An arrival whose
     * server block already stands in the section joins
     * THAT block (second-review P1: a late AniDB
     * English row appended past other servers split
     * the AniDB block and duplicated its Lazy header
     * key); a new language block of a named server
     * already standing lands after that server family
     * (separate block, adjacent); any other arrival
     * appends to the END of its own section, sorted
     * among arrivals. Visible
     * rows keep their relative order either way, so
     * nothing jumps under finger/D-pad, and grouping
     * stays clean (one Hard / Soft / Dub / Unknown
     * section, one contiguous block per server).
     */
    class FrozenQualityOrder(
        sectionOrder: List<String> = QUALITY_SECTION_ORDER
    ) {
        private val order: List<String> =
            (sectionOrder + QUALITY_SECTION_ORDER).distinct()
        private val frozenBySection =
            LinkedHashMap<String, MutableList<String>>().apply {
                order.forEach { put(it, mutableListOf()) }
            }
        private val knownIds = mutableSetOf<String>()

        /** Indices into [rows] in frozen section order. */
        fun update(
            rows: List<QualityPanelRow>,
            comparator: Comparator<QualityPanelRow>
        ): List<Int> {
            val ids = rows.map { qualityContentId(it) }
            val arrivalsBySection =
                rows.indices
                    .filter { ids[it] !in knownIds }
                    .groupBy {
                        qualitySectionOf(rows[it].group)
                    }
            // Server block identity per row id, so a
            // late arrival can find its own block.
            val serverById = HashMap<String, String>()
            // Server FAMILY per row id (named server
            // base only): language blocks of one server
            // stay adjacent as separate blocks.
            val familyById = HashMap<String, String>()
            rows.forEachIndexed { index, row ->
                // Block identity (1.23.18): server +
                // language + group — a late English
                // arrival never joins the Japanese
                // block of the same server.
                serverById.putIfAbsent(
                    ids[index],
                    listOf(
                        row.serverBase.ifBlank { row.server }
                            .ifBlank { "Server" },
                        row.language, row.group
                    ).joinToString("|") {
                        it.trim().lowercase()
                    }
                )
                familyById.putIfAbsent(
                    ids[index],
                    row.serverBase.ifBlank { row.server }
                        .trim().lowercase()
                )
            }
            for ((section, arrivals) in arrivalsBySection) {
                val sorted = arrivals.sortedWith { a, b ->
                    comparator.compare(rows[a], rows[b])
                }
                val slot = frozenBySection.getOrPut(section) {
                    mutableListOf()
                }
                for (index in sorted) {
                    if (!knownIds.add(ids[index])) continue
                    val server = serverById[ids[index]]
                    // Join the existing block of this
                    // server inside the section: insert
                    // right after its last row. Rows
                    // already visible keep their relative
                    // order; only the arrival is new.
                    val blockEnd = if (server == null) {
                        -1
                    } else {
                        slot.indexOfLast {
                            serverById[it] == server
                        }
                    }
                    // No block of this language yet, but
                    // the same NAMED server already stands
                    // in the section (AniDB Japanese
                    // visible, English late): the new
                    // language block lands right after its
                    // server family — separate block, never
                    // merged, never split past other
                    // servers. Visible rows keep their
                    // relative order. Generic "Server"
                    // rows never cluster by family.
                    val family = familyById[ids[index]]
                    val familyEnd = if (
                        blockEnd >= 0 || family.isNullOrBlank() ||
                        family == "server"
                    ) {
                        -1
                    } else {
                        slot.indexOfLast {
                            familyById[it] == family
                        }
                    }
                    val insertAfter = maxOf(blockEnd, familyEnd)
                    if (insertAfter >= 0) {
                        slot.add(insertAfter + 1, ids[index])
                    } else {
                        slot += ids[index]
                    }
                }
            }
            val indexById = HashMap<String, Int>()
            ids.forEachIndexed { index, id ->
                indexById.putIfAbsent(id, index)
            }
            return order.flatMap { section ->
                frozenBySection[section].orEmpty()
                    .mapNotNull { indexById[it] }
            }
        }
    }

    /** One rendered Quality entry: group header, server
     *  header, or row — stable content key + content
     *  type, never a positional sequence number. */
    data class QualityEntry(
        val key: String,
        val contentType: String,
        val rowIndex: Int = -1,
        val headerText: String = "",
        val group: String = "",
        val blockRowCount: Int = 1
    )

    /**
     * Entries for rows already in frozen section order:
     * ONE header per section (count = section TOTAL,
     * however the rows arrived), contiguous server
     * blocks inside it (language rides inside the row
     * label: "Japanese · 1080p"), server named once per
     * block (count = block total). Header keys are the
     * section / server identity itself — an arrival can
     * never renumber or duplicate a header.
     */
    fun buildQualityEntries(
        orderedRows: List<QualityPanelRow>,
        orderedIndices: List<Int>
    ): List<QualityEntry> {
        val entries = mutableListOf<QualityEntry>()
        // Section totals first: counts say the whole
        // section, not one arrival run.
        val sectionTotals = orderedRows.groupingBy {
            qualitySectionOf(it.group)
        }.eachCount()
        fun blockKeyOf(row: QualityPanelRow): String =
            listOf(
                qualitySectionOf(row.group),
                row.serverBase.ifBlank { row.server }
                    .ifBlank { "Server" },
                row.language, row.group
            ).joinToString("|") { it.trim().lowercase() }
        val serverTotals = orderedRows.groupingBy { row ->
            blockKeyOf(row)
        }.eachCount()
        var i = 0
        while (i < orderedRows.size) {
            val section = qualitySectionOf(orderedRows[i].group)
            var sectionEnd = i
            while (sectionEnd < orderedRows.size &&
                qualitySectionOf(
                    orderedRows[sectionEnd].group
                ) == section
            ) {
                sectionEnd++
            }
            val sectionRows = orderedRows.subList(i, sectionEnd)
            val sharedGroup = sectionRows
                .map { it.group }.distinct()
                .singleOrNull()
            entries += QualityEntry(
                key = "qg:" + section,
                contentType = "q-group",
                headerText = sharedGroup
                    ?: qualitySectionLabel(section),
                group = sharedGroup
                    ?: qualitySectionLabel(section),
                blockRowCount = sectionTotals[section]
                    ?: sectionRows.size
            )
            var j = i
            while (j < sectionEnd) {
                val serverBase = orderedRows[j].serverBase
                    .ifBlank { orderedRows[j].server }
                    .ifBlank { "Server" }
                val blockKey = blockKeyOf(orderedRows[j])
                var blockEnd = j
                while (blockEnd < sectionEnd &&
                    blockKeyOf(orderedRows[blockEnd]) ==
                    blockKey
                ) {
                    blockEnd++
                }
                val block = orderedRows.subList(j, blockEnd)
                val blockTotal = serverTotals[blockKey]
                    ?: block.size
                if (blockTotal > 1) {
                    // Server block header ONCE (1.23.18):
                    // "AniDB · Japanese · Soft sub ·
                    // 3 videos" — language/type/count
                    // stated here, qualities inside,
                    // not-stated once and only when the
                    // type truly is unknown.
                    val language = orderedRows[j].language
                        .trim()
                    val typeWords =
                        qualitySectionLabel(section)
                            .let {
                                if (it == "Type not stated") {
                                    "Not stated"
                                } else {
                                    it
                                }
                            }
                    val header = listOfNotNull(
                        serverBase,
                        language.takeIf {
                            it.isNotBlank() &&
                                !serverBase.contains(
                                    it, ignoreCase = true
                                )
                        },
                        typeWords,
                        "$blockTotal videos"
                    ).joinToString(" · ")
                    entries += QualityEntry(
                        key = "qs:" + blockKey,
                        contentType = "q-server",
                        headerText = header,
                        group = orderedRows[j].group,
                        blockRowCount = blockTotal
                    )
                }
                for (k in j until blockEnd) {
                    entries += QualityEntry(
                        key = "q:" +
                            qualityContentId(orderedRows[k]),
                        contentType = "q-row",
                        rowIndex = orderedIndices[k],
                        group = orderedRows[k].group,
                        blockRowCount = blockTotal
                    )
                }
                j = blockEnd
            }
            i = sectionEnd
        }
        return entries
    }
    data class TrackPanelRow(
        val label: String,
        val language: String?,
        val hearingImpaired: Boolean,
        val selected: Boolean,
        val key: String
    )
    /** Server name once: consecutive rows of one server show
     *  the name on the first row only. */
    fun serverNameOnce(rows: List<QualityPanelRow>): List<QualityPanelRow> {
        var lastServer: String? = null
        return rows.map { row ->
            val show = row.server.isNotBlank() && row.server != lastServer
            if (row.server.isNotBlank()) lastServer = row.server
            if (show) row else row.copy(server = "")
        }
    }
    /** Clean loading: spinner only, always. No
     *  server/source names and no stage words on the
     *  player loading screen, however long it takes;
     *  names live in Diagnostics only. */
    fun loadingLabel(elapsedMs: Long): String = ""
}
