package com.xanyme.app.data

import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilter
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.SAnime

/**
 * One source-browse visit, kept while the viewer drills
 * into a show / the player and comes Back. The browse
 * route's composition is disposed on drill-in (NavHost),
 * so plain `remember` state — search text, tab, loaded
 * pages, scroll place, applied filters — used to vanish
 * and Back landed on a fresh Popular page 1 (owner
 * complaint). This holder is the house pattern
 * ([SourceShowStore] / TvFocusMemory): a small capped
 * singleton keyed by source id, invalidated when the
 * extension instance behind the id changed (reinstall /
 * update), so a stale session never drives a new build
 * of the source.
 */
class SourceBrowseSession internal constructor(
    val sourceId: Long,
    val sourceInstance: AnimeCatalogueSource
) {
    var searchText: String = ""
    var activeQuery: String = ""
    var tab: Int = 0 // 0 = Popular, 1 = Latest
    var items: List<SAnime> = emptyList()
    var page: Int = 1
    var hasNext: Boolean = false

    /** The ONE filter instance for this visit: fetched
     *  once via getFilterList(), mutated by the filter
     *  sheet, handed to every search page so pagination
     *  walks the same filter the first page used. */
    var filterList: AnimeFilterList? = null

    /** Snapshot of the filter states as first fetched
     *  (the source's defaults) — Reset and the
     *  non-default badge compare against this, never a
     *  second getFilterList() call. */
    var filterDefaults: List<Any?>? = null

    /** True only while non-default filters are applied:
     *  browse then runs getSearchAnime even with a blank
     *  query (genre-only browsing). */
    var filtersApplied: Boolean = false

    var gridIndex: Int = 0
    var gridOffset: Int = 0
}

object SourceBrowseSessionStore {
    // A few sources deep is plenty: the viewer drills
    // in and out of one source at a time; older sessions
    // (with their poster lists) are dropped, not kept
    // for the process lifetime.
    private const val MAX_SESSIONS = 4

    private val sessions = LinkedHashMap<Long, SourceBrowseSession>()

    /**
     * The session for [source], created fresh when none
     * is held or the held one belongs to a different
     * extension instance (same id, new install). The
     * returned session is most-recently-used.
     */
    @Synchronized
    fun sessionFor(source: AnimeCatalogueSource): SourceBrowseSession {
        val held = sessions[source.id]
        if (held != null && held.sourceInstance === source) {
            // Refresh recency so the cap drops the
            // source the viewer left longest ago.
            sessions.remove(source.id)
            sessions[source.id] = held
            return held
        }
        val fresh = SourceBrowseSession(source.id, source)
        sessions.remove(source.id)
        sessions[source.id] = fresh
        while (sessions.size > MAX_SESSIONS) {
            sessions.remove(sessions.keys.first())
        }
        return fresh
    }

    @Synchronized
    fun clear() {
        sessions.clear()
    }
}

/**
 * Flattened snapshot of every filter's state, in
 * traversal order (a Group's own state, then its
 * children recursively). The filter sheet mutates the
 * live instances; Cancel restores from a snapshot taken
 * on open, Reset restores the defaults snapshot, and
 * the badge compares the live snapshot to defaults.
 * States are the API's own value types (Int / Boolean /
 * String / Sort.Selection / a Group's child list), all
 * equality-comparable.
 */
fun snapshotFilterStates(filters: AnimeFilterList): List<Any?> {
    val out = ArrayList<Any?>()
    fun walk(filter: AnimeFilter<*>) {
        out.add(filter.state)
        if (filter is AnimeFilter.Group<*>) {
            for (child in (filter.state as? List<*>).orEmpty()) {
                if (child is AnimeFilter<*>) walk(child)
            }
        }
    }
    for (filter in filters) walk(filter)
    return out
}

/** Put a [snapshotFilterStates] snapshot back into the
 *  same instances it was taken from. A snapshot that
 *  does not line up with the list (different shape) is
 *  ignored rather than half-applied. */
@Suppress("UNCHECKED_CAST")
fun restoreFilterStates(filters: AnimeFilterList, snapshot: List<Any?>) {
    if (snapshotFilterStates(filters).size != snapshot.size) return
    var index = 0
    fun walk(filter: AnimeFilter<*>) {
        (filter as AnimeFilter<Any?>).state = snapshot[index++]
        if (filter is AnimeFilter.Group<*>) {
            for (child in (filter.state as? List<*>).orEmpty()) {
                if (child is AnimeFilter<*>) walk(child)
            }
        }
    }
    for (filter in filters) walk(filter)
}

/** Whether the live filter states differ from the
 *  defaults snapshot — the Filters badge/dot and the
 *  applied flag both read this, so applying untouched
 *  defaults is just Popular/Latest again. */
fun filtersAreNonDefault(
    filters: AnimeFilterList,
    defaults: List<Any?>?
): Boolean =
    defaults != null && snapshotFilterStates(filters) != defaults

/** TriState tap cycle, plain words in the sheet:
 *  Ignore → Include → Exclude → Ignore. */
fun triStateNext(state: Int): Int = when (state) {
    AnimeFilter.TriState.STATE_IGNORE ->
        AnimeFilter.TriState.STATE_INCLUDE
    AnimeFilter.TriState.STATE_INCLUDE ->
        AnimeFilter.TriState.STATE_EXCLUDE
    else -> AnimeFilter.TriState.STATE_IGNORE
}

fun triStateLabel(state: Int): String = when (state) {
    AnimeFilter.TriState.STATE_INCLUDE -> "Include"
    AnimeFilter.TriState.STATE_EXCLUDE -> "Exclude"
    else -> "Ignore"
}
