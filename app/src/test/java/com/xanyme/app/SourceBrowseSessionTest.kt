package com.xanyme.app

import com.xanyme.app.data.SourceBrowseSessionStore
import com.xanyme.app.data.filtersAreNonDefault
import com.xanyme.app.data.restoreFilterStates
import com.xanyme.app.data.snapshotFilterStates
import com.xanyme.app.data.triStateLabel
import com.xanyme.app.data.triStateNext
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilter
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Source-browse session preservation + filter snapshot
 * contracts: the holder keeps one visit per source
 * (capped, invalidated when the extension instance
 * changes), and filter snapshots round-trip every
 * AnimeFilter type including a Genre Group of TriState
 * children — Cancel/Reset/badge all ride this.
 */
class SourceBrowseSessionTest {

    private class FakeSource(
        override val id: Long,
        override val name: String = "Fake"
    ) : AnimeCatalogueSource {
        override val lang: String = "en"
        override val supportsLatest: Boolean = true
        override suspend fun getPopularAnime(page: Int) =
            AnimesPage(emptyList(), false)
        override suspend fun getSearchAnime(
            page: Int,
            query: String,
            filters: AnimeFilterList
        ) = AnimesPage(emptyList(), false)
        override suspend fun getLatestUpdates(page: Int) =
            AnimesPage(emptyList(), false)
        override fun getFilterList(): AnimeFilterList =
            AnimeFilterList(emptyList())
        override suspend fun getAnimeDetails(
            anime: SAnime
        ): SAnime = anime
        override suspend fun getEpisodeList(
            anime: SAnime
        ): List<SEpisode> = emptyList()
        override suspend fun getSeasonList(
            anime: SAnime
        ): List<SAnime> = emptyList()
        override suspend fun getHosterList(
            episode: SEpisode
        ): List<Hoster> = emptyList()
        override suspend fun getVideoList(
            hoster: Hoster
        ): List<Video> = emptyList()
    }

    private class Genre(name: String) :
        AnimeFilter.TriState(name)

    private class GenreGroup(children: List<Genre>) :
        AnimeFilter.Group<Genre>("Genre", children)

    private class TypeSelect :
        AnimeFilter.Select<String>(
            "Type", arrayOf("All", "TV", "Movie")
        )

    private class YearText : AnimeFilter.Text("Year")

    private class DubCheck : AnimeFilter.CheckBox("Dub only")

    private class SortBy :
        AnimeFilter.Sort("Sort by", arrayOf("Name", "Date"))

    private fun sampleFilters(): AnimeFilterList =
        AnimeFilterList(
            AnimeFilter.Header("Browse"),
            GenreGroup(listOf(Genre("Action"), Genre("Drama"))),
            TypeSelect(),
            YearText(),
            DubCheck(),
            SortBy()
        )

    @Before
    fun clearStore() {
        SourceBrowseSessionStore.clear()
    }

    @Test
    fun sessionIsKeptPerSourceInstance() {
        val source = FakeSource(11L)
        val first = SourceBrowseSessionStore.sessionFor(source)
        first.searchText = "naruto"
        first.tab = 1
        first.page = 3
        val again = SourceBrowseSessionStore.sessionFor(source)
        assertSame(first, again)
        assertEquals("naruto", again.searchText)
        assertEquals(1, again.tab)
        assertEquals(3, again.page)
    }

    @Test
    fun changedExtensionInstanceInvalidatesSession() {
        val old = FakeSource(11L)
        val held = SourceBrowseSessionStore.sessionFor(old)
        held.searchText = "stale"
        // Same id, new instance: reinstall/update.
        val fresh = SourceBrowseSessionStore
            .sessionFor(FakeSource(11L))
        assertNotSame(held, fresh)
        assertEquals("", fresh.searchText)
    }

    @Test
    fun sessionCapDropsOldestSource() {
        val sources = (1L..5L).map { FakeSource(it) }
        val sessions = sources.map {
            SourceBrowseSessionStore.sessionFor(it)
        }
        // Cap is a few sources: the first visit fell
        // out, the rest are still held.
        assertNotSame(
            sessions[0],
            SourceBrowseSessionStore.sessionFor(sources[0])
        )
        assertSame(
            sessions[4],
            SourceBrowseSessionStore.sessionFor(sources[4])
        )
    }

    @Test
    fun filterSnapshotRoundTripsEveryType() {
        val filters = sampleFilters()
        val defaults = snapshotFilterStates(filters)
        assertFalse(filtersAreNonDefault(filters, defaults))

        val genre = (filters[1] as GenreGroup).state
        genre[0].state = AnimeFilter.TriState.STATE_INCLUDE
        genre[1].state = AnimeFilter.TriState.STATE_EXCLUDE
        (filters[2] as TypeSelect).state = 2
        (filters[3] as YearText).state = "2024"
        (filters[4] as DubCheck).state = true
        (filters[5] as SortBy).state =
            AnimeFilter.Sort.Selection(1, ascending = true)
        assertTrue(filtersAreNonDefault(filters, defaults))

        // Cancel/Reset road: defaults back into the
        // same instances.
        restoreFilterStates(filters, defaults)
        assertFalse(filtersAreNonDefault(filters, defaults))
        assertEquals(
            AnimeFilter.TriState.STATE_IGNORE, genre[0].state
        )
        assertEquals(0, (filters[2] as TypeSelect).state)
        assertEquals("", (filters[3] as YearText).state)
        assertFalse((filters[4] as DubCheck).state)
        assertNull((filters[5] as SortBy).state)
    }

    @Test
    fun mismatchedSnapshotIsIgnoredNotHalfApplied() {
        val filters = sampleFilters()
        (filters[3] as YearText).state = "2024"
        restoreFilterStates(filters, listOf(1, 2))
        assertEquals("2024", (filters[3] as YearText).state)
    }

    @Test
    fun triStateCyclesInPlainWords() {
        var state = AnimeFilter.TriState.STATE_IGNORE
        assertEquals("Ignore", triStateLabel(state))
        state = triStateNext(state)
        assertEquals("Include", triStateLabel(state))
        state = triStateNext(state)
        assertEquals("Exclude", triStateLabel(state))
        state = triStateNext(state)
        assertEquals("Ignore", triStateLabel(state))
    }
}
