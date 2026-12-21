package com.xanyme.app.data

// ============================================================
// LearnedTiers — per-leg tier honesty (1.22.62)
// Owns: Native / Assisted / Portal / Terminal word for
// each leg, one plain verdict line, leg pills, the one
// primary next road. Pure: no I/O, no Android.
// Must never break: Assisted never reads plain Working;
// Portal never ticks catalog; Terminal names the block;
// a leg is Native only when re-derivation proved it.
// ============================================================

/** How one leg reaches the viewer. */
enum class LearnedTier {
    NATIVE, ASSISTED, PORTAL, TERMINAL
}

/** Legs shown as pills, in reading order. */
val LEARNED_LEG_ORDER = listOf(
    "catalog", "search", "details", "episodes",
    "servers", "stream", "subtitles"
)

private fun legTitle(leg: String): String =
    when (leg) {
        "catalog" -> "Catalogue"
        else -> leg.replaceFirstChar { it.uppercase() }
    }

/**
 * Tier for every leg from evidence already earned.
 * [assistedStream] is true only after a fresh assisted
 * resolve handed a stream to the player (or capture
 * proved the site player plays while native stream
 * stayed unproven and stated servers exist to resolve).
 * [postLegs] are legs whose only seen road is POST.
 * Pure.
 */
fun learnedLegTiers(
    legs: Map<String, String>,
    portalMode: String = "",
    postLegs: Set<String> = emptySet(),
    assistedStream: Boolean = false,
    nextRoad: String = ""
): Map<String, LearnedTier> {
    fun proven(leg: String) =
        legs[leg] == LearnedLeg.PROVEN.name
    val out = LinkedHashMap<String, LearnedTier>()
    for (leg in LEARNED_LEG_ORDER) {
        out[leg] = when {
            // Portal browse replaces only catalog;
            // the catalog leg itself stays unproven.
            leg == "catalog" &&
                portalMode == "ANILIST" &&
                !proven("catalog") ->
                LearnedTier.PORTAL
            proven(leg) &&
                leg == "stream" && assistedStream ->
                LearnedTier.ASSISTED
            proven(leg) -> LearnedTier.NATIVE
            // Servers stated + site player seen
            // playing: the assisted road can resolve
            // them one at a time on tap.
            leg == "servers" && assistedStream ->
                LearnedTier.ASSISTED
            leg == "stream" && assistedStream ->
                LearnedTier.ASSISTED
            leg == "subtitles" &&
                legs[leg] == "HARD_SUB" ->
                LearnedTier.NATIVE
            leg in postLegs ->
                LearnedTier.TERMINAL
            nextRoad == "TERMINAL" ||
                nextRoad == "POST_CATALOG_TERMINAL" ->
                LearnedTier.TERMINAL
            else -> LearnedTier.TERMINAL
        }
    }
    return out
}

/** One pill: "Stream · Assisted ✓". Pure. */
data class LearnedLegPill(
    val leg: String,
    val label: String,
    val tier: LearnedTier,
    val proven: Boolean
)

fun learnedLegPills(
    legs: Map<String, String>,
    tiers: Map<String, LearnedTier>
): List<LearnedLegPill> = LEARNED_LEG_ORDER.map { leg ->
    val proven = legs[leg] == LearnedLeg.PROVEN.name ||
        legs[leg] == "HARD_SUB"
    val tierWord = when (tiers[leg]) {
        LearnedTier.NATIVE -> "Ready"
        LearnedTier.ASSISTED -> "With help"
        LearnedTier.PORTAL -> "AniList"
        else -> "Not yet"
    }
    LearnedLegPill(
        leg = leg,
        label = legTitle(leg) + " · " + tierWord +
            if (proven) " ✓" else "",
        tier = tiers[leg] ?: LearnedTier.TERMINAL,
        proven = proven
    )
}

/**
 * The one plain verdict line. Never repeats stage
 * detail, never calls Assisted or Portal "Working".
 * Pure.
 */
fun learnedTierVerdict(
    legs: Map<String, String>,
    tiers: Map<String, LearnedTier>,
    portalMode: String = "",
    displayName: String = ""
): String {
    fun proven(leg: String) =
        legs[leg] == LearnedLeg.PROVEN.name
    val name = displayName.ifBlank { "This site" }
    val coreNative = listOf(
        "catalog", "details", "episodes",
        "servers", "stream"
    ).all {
        proven(it) && tiers[it] == LearnedTier.NATIVE
    }
    return when {
        coreNative && proven("search") ->
            "$name is working."
        coreNative ->
            "$name is working — search may not work."
        tiers["stream"] == LearnedTier.ASSISTED &&
            proven("stream") &&
            portalMode == "ANILIST" ->
            "$name plays with help — browse " +
                "from AniList."
        tiers["stream"] == LearnedTier.ASSISTED &&
            proven("stream") ->
            "$name plays with help."
        tiers["stream"] == LearnedTier.ASSISTED ->
            "$name can play with help — open " +
                "an episode to play."
        portalMode == "ANILIST" && proven("stream") ->
            "$name plays with help — browse " +
                "from AniList."
        proven("stream") ->
            "$name can play — some parts " +
                "still need repair."
        proven("episodes") ->
            "$name episodes are ready — " +
                "playing is not ready yet."
        proven("catalog") ->
            "$name catalogue is ready — " +
                "playing is not ready yet."
        else ->
            "$name is not ready yet."
    }
}

/** The one big primary next road. Pure. */
enum class LearnedPrimaryRoad {
    USE_SOURCE, GUIDED_CAPTURE, UNLOCK_LEARN,
    COPY_REPORT, LEARN
}

fun learnedPrimaryRoad(
    legs: Map<String, String>,
    tiers: Map<String, LearnedTier>,
    portalMode: String = "",
    nextRoad: String = ""
): LearnedPrimaryRoad {
    fun proven(leg: String) =
        legs[leg] == LearnedLeg.PROVEN.name
    val usable = proven("stream") ||
        tiers["stream"] == LearnedTier.ASSISTED ||
        (portalMode == "ANILIST" &&
            proven("search") && proven("episodes"))
    return when {
        usable -> LearnedPrimaryRoad.USE_SOURCE
        nextRoad == "TERMINAL" ||
            nextRoad == "POST_CATALOG_TERMINAL" ->
            LearnedPrimaryRoad.COPY_REPORT
        nextRoad == "GUIDED_PHASES" ||
            nextRoad == "CAPTURE_PLAY" ->
            LearnedPrimaryRoad.GUIDED_CAPTURE
        legs.isEmpty() -> LearnedPrimaryRoad.LEARN
        else -> LearnedPrimaryRoad.UNLOCK_LEARN
    }
}

/** Post legs named in stored postRoads lines. Pure. */
fun learnedPostLegNames(
    postRoads: List<String>
): Set<String> = postRoads.mapNotNull {
    it.substringBefore(' ').trim().lowercase()
        .takeIf { leg -> leg in LEARNED_LEG_ORDER ||
            leg == "resolve" }
        ?.let { leg ->
            if (leg == "resolve") "stream" else leg
        }
}.toSet()
