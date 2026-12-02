package com.xanyme.app

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.drawable.BitmapDrawable
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import coil.ImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.xanyme.app.data.GraphQlResponse
import com.xanyme.app.data.MediaWrapper
import com.xanyme.app.data.StreamingEpisode
import com.xanyme.app.data.anchorEpisodes
import com.xanyme.app.data.buildStreamEpisodeMap
import com.xanyme.app.ui.screens.DetailsEpisodeRow
import com.xanyme.app.ui.theme.XanymeTheme
import eu.kanade.tachiyomi.animesource.model.SEpisode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Item 2 gates (1.8.0): episode thumbnails on the AniList
 * Details rows. The owner's box photos (One Piece) showed plain
 * "Episode N" titles and empty thumbnail boxes on episodes
 * AniList carries. Live AniList was NOT reachable from the
 * sandbox during the investigation (curl to
 * graphql.anilist.co timed out, HTTP 000 — stated plainly in
 * the delivery report), so the path is proven here by fixture +
 * code-path elimination, link by link:
 *
 *  1. WIRE: a GraphQL response in One Piece's real data shape
 *     (Media id 21, "Episode N - Title" streamingEpisodes with
 *     Crunchyroll-style thumbnail URLs) parses through the
 *     production Gson wire types into Media.streamingEpisodes —
 *     the Gson/MediaWrapper mapping is NOT the break.
 *  2. MAP: buildStreamEpisodeMap keys those entries by the
 *     number in their titles, strips the prefix, and MERGES
 *     duplicate entries per number — the pre-1.8.0 first-wins
 *     builder lost a number outright when its first entry
 *     carried no thumbnail and a later duplicate did.
 *  3. ANCHOR + ROW: anchorEpisodes carries the fixture
 *     thumbnail onto the row, and the production
 *     DetailsEpisodeRow requests EXACTLY that URL (recorded at
 *     the Coil interceptor) for a covered episode; an uncovered
 *     episode requests NO episode thumbnail and shows the
 *     designed placeholder (the "EP n" node over the styled
 *     block, or the show's cover art when one is passed).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class EpisodeThumbnailGateTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    companion object {
        /** Every image-model data value a row asked Coil for. */
        val requestedData = CopyOnWriteArrayList<Any?>()

        const val EP20_THUMB =
            "https://img1.ak.crunchyroll.com/i/spire3/ep20still/thumbnail.1609744491.jpg"
        const val EP49_THUMB =
            "https://img1.ak.crunchyroll.com/i/spire3/ep49still/thumbnail.1612345678.jpg"
        const val EP50_THUMB =
            "https://img1.ak.crunchyroll.com/i/spire3/ep50still/thumbnail.1612349999.jpg"
        const val COVER_URL = "fake://one-piece-cover"

        // One Piece's real AniList data shape (Media id 21):
        // streamingEpisodes in airing order, titles
        // "Episode N - <title>", thumbnail a still URL. Episode
        // 49 appears TWICE — the multi-site duplicate shape —
        // its first entry carrying no thumbnail.
        val ONE_PIECE_JSON = """
        {"data":{"Media":{"id":21,"episodes":1160,"streamingEpisodes":[
          {"title":"Episode 20 - Famous Cook! Sanji of the Floating Restaurant","thumbnail":"$EP20_THUMB"},
          {"title":"Episode 49 - Kuro's Ultimate Technique! Kuro vs. Luffy, Final Battle!","thumbnail":null},
          {"title":"Episode 49 - Kuro's Ultimate Technique! Kuro vs. Luffy, Final Battle!","thumbnail":"$EP49_THUMB"},
          {"title":"Episode 50","thumbnail":"$EP50_THUMB"}
        ]}}}
        """
    }

    private class RecordingInterceptor : Interceptor {
        override suspend fun intercept(chain: Interceptor.Chain): coil.request.ImageResult {
            requestedData += chain.request.data
            val bmp = Bitmap.createBitmap(300, 168, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(AndroidColor.rgb(0, 0, 220))
            return coil.request.SuccessResult(
                drawable = BitmapDrawable(chain.request.context.resources, bmp),
                request = chain.request,
                dataSource = DataSource.MEMORY
            )
        }
    }

    @Before
    fun fakeCoil() {
        requestedData.clear()
        coil.Coil.setImageLoader(
            ImageLoader.Builder(RuntimeEnvironment.getApplication())
                .components { add(RecordingInterceptor()) }
                .build()
        )
    }

    private fun parsedMedia(): com.xanyme.app.data.Media? {
        val resp: GraphQlResponse<MediaWrapper> = Gson().fromJson(
            ONE_PIECE_JSON,
            object : TypeToken<GraphQlResponse<MediaWrapper>>() {}.type
        )
        return resp.data?.Media
    }

    // ---- 1. Wire: Gson mapping is not the break ----

    @Test
    fun wire_onePieceShape_parsesIntoStreamingEpisodes() {
        val media = parsedMedia()
        assertEquals(21, media?.id)
        val eps = media?.streamingEpisodes
        assertEquals(4, eps?.size)
        assertEquals(EP20_THUMB, eps?.get(0)?.thumbnail)
        assertTrue(eps?.get(0)?.title?.startsWith("Episode 20 - ") == true)
    }

    // ---- 2. Map: keying, stripping, duplicate merge ----

    @Test
    fun map_keysByTitleNumber_stripsPrefix_mergesDuplicates() {
        val map = buildStreamEpisodeMap(parsedMedia()?.streamingEpisodes)
        assertEquals(EP20_THUMB, map[20]?.thumbnail)
        assertEquals(
            "Famous Cook! Sanji of the Floating Restaurant",
            map[20]?.title
        )
        // The duplicate merge: episode 49's thumbnail comes from
        // its SECOND entry — first-wins would have kept null.
        assertEquals(EP49_THUMB, map[49]?.thumbnail)
        assertEquals(
            "Kuro's Ultimate Technique! Kuro vs. Luffy, Final Battle!",
            map[49]?.title
        )
        // A bare "Episode 50" entry: number parses, title stays
        // null (the row falls back to the source's own name),
        // thumbnail survives.
        assertEquals(EP50_THUMB, map[50]?.thumbnail)
        assertNull(map[50]?.title)
    }

    @Test
    fun map_blankEntryClaimsNoPositionalNumber() {
        // An entry carrying neither title nor thumbnail must not
        // claim the positional number of the real entry after it.
        val map = buildStreamEpisodeMap(
            listOf(
                StreamingEpisode(title = null, thumbnail = null),
                StreamingEpisode(
                    title = "A Title With No Number",
                    thumbnail = "fake://positional"
                )
            )
        )
        assertEquals("fake://positional", map[2]?.thumbnail)
        assertNull(map[1])
    }

    // ---- 3. Anchor + row: the image model IS the fixture URL ----

    private fun sourceEp(n: Int): SEpisode = SEpisode.create().apply {
        episode_number = n.toFloat()
        name = "Episode $n"
        url = "/episode/$n"
        preview_url = null
    }

    @Test
    fun row_coveredEpisode_requestsFixtureThumbnail_uncoveredShowsPlaceholder() {
        val map = buildStreamEpisodeMap(parsedMedia()?.streamingEpisodes)
        val anchored = anchorEpisodes(
            50,
            map,
            listOf(sourceEp(20), sourceEp(23), sourceEp(49))
        )
        val ep20 = anchored.first { it.number == 20 }
        val ep23 = anchored.first { it.number == 23 }
        assertEquals(EP20_THUMB, ep20.thumbnail)
        assertNull("episode 23 is not in AniList's list here", ep23.thumbnail)

        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Column {
                    DetailsEpisodeRow(
                        aep = ep20,
                        isTv = true,
                        watchedEp = 0,
                        prog = null,
                        showDurationMins = 24,
                        sourceName = "ProofSource",
                        isJumpTarget = false,
                        onJumpTargetReady = {},
                        onPlay = {},
                        onActions = {},
                        onToggleWatched = {}
                    )
                    DetailsEpisodeRow(
                        aep = ep23,
                        isTv = true,
                        watchedEp = 0,
                        prog = null,
                        showDurationMins = 24,
                        sourceName = "ProofSource",
                        isJumpTarget = false,
                        onJumpTargetReady = {},
                        onPlay = {},
                        onActions = {},
                        onToggleWatched = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        // The covered row's title is AniList's real title, and
        // its image model is exactly the fixture thumbnail URL.
        composeRule.onNodeWithText(
            "E20 - Famous Cook! Sanji of the Floating Restaurant",
            useUnmergedTree = true
        ).assertIsDisplayed()
        assertTrue(
            "covered row never requested its thumbnail: $requestedData",
            requestedData.contains(EP20_THUMB)
        )
        // The uncovered row: plain fallback title, the designed
        // placeholder's EP node, and NO thumbnail request.
        composeRule.onNodeWithText("Episode 23", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("EP 23", useUnmergedTree = true)
            .assertIsDisplayed()
        assertEquals(
            "uncovered row must request no episode image without a cover",
            listOf(EP20_THUMB),
            requestedData.toList()
        )
    }

    @Test
    fun row_uncoveredEpisode_withCover_requestsCoverAsPlaceholderArt() {
        val ep23 = anchorEpisodes(50, emptyMap(), listOf(sourceEp(23)))
            .first { it.number == 23 }
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                Column {
                    DetailsEpisodeRow(
                        aep = ep23,
                        isTv = true,
                        coverUrl = COVER_URL,
                        watchedEp = 0,
                        prog = null,
                        showDurationMins = 24,
                        sourceName = "ProofSource",
                        isJumpTarget = false,
                        onJumpTargetReady = {},
                        onPlay = {},
                        onActions = {},
                        onToggleWatched = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(listOf(COVER_URL), requestedData.toList())
        composeRule.onNodeWithText("EP 23", useUnmergedTree = true)
            .assertIsDisplayed()
    }
}
