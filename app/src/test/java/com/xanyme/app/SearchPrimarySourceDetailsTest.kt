package com.xanyme.app

import com.xanyme.app.data.parseMalSearchHits
import com.xanyme.app.ui.screens.cleanSourceMeta
import com.xanyme.app.ui.screens.sourceStatusLabel
import eu.kanade.tachiyomi.animesource.model.SAnime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 1.22.13 owner fixes, pure contracts:
 *  - MAL-primary search parses MAL's catalogue answer in
 *    MAL's order (failure = null, no matches = empty);
 *  - source metadata that only says "unknown" is hidden;
 *  - an unknown source status has no label to show.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class SearchPrimarySourceDetailsTest {

    @Test
    fun malSearch_parsesHitsInMalOrder() {
        val body = """
            {"data":[
              {"node":{"id":52991,"title":"Sousou no Frieren",
                "main_picture":{"medium":"https://example.com/m.jpg",
                                "large":"https://example.com/l.jpg"},
                "alternative_titles":{"en":"Frieren: Beyond Journey's End"},
                "mean":9.3,"num_episodes":28,"status":"finished_airing",
                "media_type":"tv","start_season":{"year":2023,"season":"fall"},
                "genres":[{"id":2,"name":"Adventure"}]}},
              {"node":{"id":0,"title":"Broken row"}},
              {"node":{"id":21,"title":"One Piece"}}
            ]}
        """.trimIndent()
        val hits = parseMalSearchHits(body)
        assertEquals(listOf(52991, 21), hits?.map { it.malId })
        assertEquals("Frieren: Beyond Journey's End", hits?.first()?.englishTitle)
        assertEquals("https://example.com/l.jpg", hits?.first()?.pictureUrl)
        assertEquals(28, hits?.first()?.episodes)
        assertEquals(listOf("Adventure"), hits?.first()?.genres)
    }

    @Test
    fun malSearch_failureIsNull_emptyIsEmpty() {
        assertNull(parseMalSearchHits("not json"))
        assertNull(parseMalSearchHits("{}"))
        assertTrue(parseMalSearchHits("""{"data":[]}""")!!.isEmpty())
    }

    @Test
    fun cleanSourceMeta_hidesWholeUnknowns() {
        assertEquals("", cleanSourceMeta("Unknown"))
        assertEquals("", cleanSourceMeta("N/A"))
        assertEquals("", cleanSourceMeta("No synopsis available."))
        assertEquals("", cleanSourceMeta("Duration ? | Episodes ? | UNKNOWN"))
        assertEquals("Action, Drama", cleanSourceMeta("Action, Drama"))
    }

    @Test
    fun sourceStatusLabel_unknownHidden() {
        assertNull(sourceStatusLabel(SAnime.UNKNOWN))
        assertEquals("Ongoing", sourceStatusLabel(SAnime.ONGOING))
        assertEquals("Completed", sourceStatusLabel(SAnime.COMPLETED))
    }
}
