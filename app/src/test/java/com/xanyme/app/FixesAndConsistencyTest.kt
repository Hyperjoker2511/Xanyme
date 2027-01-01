package com.xanyme.app

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import com.xanyme.app.data.SourceDomain
import com.xanyme.app.data.SourceWebUnlock
import com.xanyme.app.data.StreamTyping
import com.xanyme.app.data.VideoLink
import com.xanyme.app.ui.components.Pack
import com.xanyme.app.ui.screens.TrackOption
import com.xanyme.app.ui.screens.audioVariantQualifier
import com.xanyme.app.ui.screens.buildAudioMediaItem
import com.xanyme.app.ui.screens.dedupeTrackOptions
import com.xanyme.app.ui.screens.effectiveSubType
import com.xanyme.app.ui.theme.AppearanceStore
import com.xanyme.app.ui.theme.BackgroundDark
import com.xanyme.app.ui.theme.SurfaceDark
import com.xanyme.app.ui.theme.SurfaceVariantDark
import com.xanyme.app.ui.theme.TextSecondary
import com.xanyme.app.ui.tv.TvColors
import eu.kanade.tachiyomi.network.HttpException
import keiyoushi.network.throwForHttpError
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FixesAndConsistencyTest {

    @Test
    fun isChallengePage_recognizesTurnstileAndLocalizedTitles() {
        assertTrue(SourceWebUnlock.isChallengePage("https://challenges.cloudflare.com/turnstile/v0", ""))
        assertTrue(SourceWebUnlock.isChallengePage("https://example.com/cdn-cgi/l/chk_jschl", ""))
        assertTrue(SourceWebUnlock.isChallengePage("https://example.com/", "Checking if the site connection is secure"))
        assertTrue(SourceWebUnlock.isChallengePage("https://example.com/", "DDoS-Guard"))
        assertTrue(SourceWebUnlock.isChallengePage("https://example.com/", "Un instant…"))
        assertTrue(SourceWebUnlock.isChallengePage("https://example.com/", "Um momento…"))
        assertTrue(SourceWebUnlock.isChallengePage("https://example.com/", "Ein Moment bitte"))
        assertTrue(SourceWebUnlock.isChallengePage("https://example.com/", "Un momento"))
        assertTrue(SourceWebUnlock.isChallengePage("https://example.com/", "Bir dakika"))
        assertTrue(SourceWebUnlock.isChallengePage("https://example.com/", "请稍候"))
        assertTrue(SourceWebUnlock.isChallengePage("https://example.com/", "しばらくお待ちください"))
        assertTrue(SourceWebUnlock.isChallengePage("https://example.com/", "잠시만 기다려"))
        assertTrue(SourceWebUnlock.isChallengePage("https://example.com/", "Подождите немного"))
        assertFalse(SourceWebUnlock.isChallengePage("https://example.com/anime", "Watch Anime Online"))
    }

    @Test
    fun computeRewrites_includesHostMappingsAndMirrorOnlyRemovedOld() {
        val profile = SourceDomain.Profile(
            declaredBase = "https://old.example.com",
            mainBase = null,
            mirrors = listOf("https://mirror.example.com"),
            removedHosts = setOf("old.example.com"),
            hostMappings = mapOf("api-old.example.com" to "https://api-new.example.com")
        )
        val rewrites = SourceDomain.computeRewrites(mapOf("pkg:test" to profile))
        assertEquals("https://mirror.example.com", rewrites["old.example.com"]?.second)
        assertEquals("https://api-new.example.com", rewrites["api-old.example.com"]?.second)
    }

    @Test
    fun scoreDomainPref_recognizesCommonCustomUrlKeys() {
        val keys = listOf("customurl", "websiteurl", "siteaddress", "altdomain", "fallbackdomain")
        for (k in keys) {
            val score = SourceDomain.scoreDomainPref(
                SourceDomain.DomainPrefCandidate(
                    key = k,
                    title = "Custom URL",
                    currentValue = "https://anime.mytestsite.org",
                    values = emptyList(),
                    isList = false
                )
            )
            assertTrue("Expected positive score for key=$k, got $score", score > 0)
        }
    }

    @Test
    fun throwForHttpError_preservesCloudflareAndRetryHeaders() {
        val response = Response.Builder()
            .request(Request.Builder().url("https://example.com/page").build())
            .protocol(Protocol.HTTP_1_1)
            .code(403)
            .message("Forbidden")
            .header("cf-mitigated", "challenge")
            .header("Server", "cloudflare")
            .header("Retry-After", "12")
            .body("blocked".toResponseBody())
            .build()
        try {
            throwForHttpError(response)
            fail("Expected HttpException")
        } catch (e: HttpException) {
            assertEquals(403, e.code)
            assertEquals("challenge", e.cfMitigated)
            assertEquals("cloudflare", e.server)
            assertEquals("12", e.retryAfter)
        }
    }

    @Test
    fun streamTyping_detectsQueryAndPathHintsWithoutBreakingProgressive() {
        assertEquals(
            MimeTypes.APPLICATION_M3U8,
            StreamTyping.explicitMime("https://cdn.example.com/stream?mime=hls&id=1")
        )
        assertEquals(
            MimeTypes.APPLICATION_M3U8,
            StreamTyping.explicitMime("https://cdn.example.com/hls/master")
        )
        assertEquals(
            MimeTypes.APPLICATION_MPD,
            StreamTyping.explicitMime("https://cdn.example.com/dash/manifest")
        )
        assertNull(StreamTyping.explicitMime("https://cdn.example.com/hls/video.mp4"))
        assertNull(StreamTyping.explicitMime("https://cdn.example.com/audio.mp3?mime=hls"))
    }

    @Test
    fun buildAudioMediaItem_doesNotForceHlsOnProgressiveAudio() {
        val mp3 = buildAudioMediaItem(
            "https://cdn.example.com/dub.mp3",
            StreamTyping.MimeOverride.FORCE_HLS
        )
        assertNull(mp3.localConfiguration?.mimeType)

        val opus = buildAudioMediaItem(
            "https://cdn.example.com/dub.opus",
            StreamTyping.MimeOverride.FORCE_HLS
        )
        assertNull(opus.localConfiguration?.mimeType)

        val extensionless = buildAudioMediaItem(
            "https://cdn.example.com/audio/stream",
            StreamTyping.MimeOverride.FORCE_HLS
        )
        assertEquals(MimeTypes.APPLICATION_M3U8, extensionless.localConfiguration?.mimeType)
    }

    @Test
    fun effectiveSubType_overridesMislabeledHardWhenRealSubsExist() {
        val hardWithOwnSubs = VideoLink(
            url = "https://cdn.example.com/master.m3u8",
            quality = "Hard sub 1080p",
            subType = "hard",
            subtitleUrls = listOf("English" to "https://cdn.example.com/en.vtt")
        )
        assertEquals("soft", effectiveSubType(hardWithOwnSubs))

        val hardWithEmbeddedText = VideoLink(
            url = "https://cdn.example.com/master.m3u8",
            quality = "Hard sub 1080p",
            subType = "hard"
        )
        assertEquals("soft", effectiveSubType(hardWithEmbeddedText, embeddedTextTracks = true))

        val hardWithBorrowedSubs = VideoLink(
            url = "https://cdn.example.com/master.m3u8",
            quality = "Hard sub 1080p",
            subType = "hard",
            subtitleUrls = listOf("English" to "https://cdn.example.com/en.vtt"),
            borrowedSubtitlesFrom = "Soft Server"
        )
        assertEquals("hard", effectiveSubType(hardWithBorrowedSubs))

        val dubWithEmbeddedText = VideoLink(
            url = "https://cdn.example.com/dub.m3u8",
            quality = "Dub 1080p",
            subType = "dub"
        )
        assertEquals("dub", effectiveSubType(dubWithEmbeddedText, embeddedTextTracks = true))
    }

    @Test
    fun dedupeTrackOptions_preservesDistinctSameLanguageVariants() {
        val stereo = TrackOption(
            label = "English",
            selected = true,
            format = Format.Builder().setLanguage("en").setChannelCount(2).build(),
            key = "a:0"
        )
        val stereoTwin = TrackOption(
            label = "English",
            selected = false,
            format = Format.Builder().setLanguage("en").setChannelCount(2).build(),
            key = "a:1"
        )
        val surround = TrackOption(
            label = "English (5.1)",
            selected = false,
            format = Format.Builder().setLanguage("en").setChannelCount(6).build(),
            key = "a:2"
        )
        val commentary = TrackOption(
            label = "English Commentary",
            selected = false,
            format = Format.Builder().setLanguage("en").setLabel("English Commentary").build(),
            key = "a:3"
        )
        assertEquals("5.1", audioVariantQualifier(surround.label, surround.format))
        assertEquals("commentary", audioVariantQualifier(commentary.label, commentary.format))

        val result = dedupeTrackOptions(listOf(stereo, stereoTwin, surround, commentary))
        assertEquals(3, result.size)
        assertTrue(result.any { it.key == "a:0" && it.selected })
        assertTrue(result.any { it.key == "a:2" })
        assertTrue(result.any { it.key == "a:3" })
    }

    @Test
    fun darkPalettes_stayUnifiedAcrossThemeMobileAndTv() {
        val context = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.content.Context>()
        val prevMode = AppearanceStore.themeMode
        val prevAmoled = AppearanceStore.amoled
        try {
            AppearanceStore.setThemeMode(context, "dark")
            AppearanceStore.setAmoled(context, false)
            assertEquals(BackgroundDark, Pack.Bg)
            assertEquals(BackgroundDark, TvColors.Bg)
            assertEquals(SurfaceDark, Pack.Surface)
            assertEquals(SurfaceDark, TvColors.Surface)
            assertEquals(SurfaceVariantDark, Pack.Card2)
            assertEquals(SurfaceVariantDark, TvColors.Surface2)
            assertEquals(Pack.Card, TvColors.Card)
            assertEquals(TextSecondary, Pack.Muted)
            assertEquals(TextSecondary, TvColors.Secondary)
        } finally {
            AppearanceStore.setThemeMode(context, prevMode)
            AppearanceStore.setAmoled(context, prevAmoled)
        }
    }

    @Test
    fun customizationBundle_presetsRowOrderAndDensityWork() {
        val context = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.content.Context>()
        val prevDensity = AppearanceStore.gridDensity
        val prevMarkers = AppearanceStore.seekbarMarkers
        val prevPreset = AppearanceStore.lookPreset
        try {
            // New theme presets resolve uniquely without breaking existing ones.
            AppearanceStore.applyLookPreset(context, AppearanceStore.LOOK_HIGH_CONTRAST_TV)
            assertEquals(AppearanceStore.LOOK_HIGH_CONTRAST_TV, AppearanceStore.lookPreset)
            AppearanceStore.applyLookPreset(context, AppearanceStore.LOOK_COZY_ROUNDED)
            assertEquals(AppearanceStore.LOOK_COZY_ROUNDED, AppearanceStore.lookPreset)

            // Grid density adjusts both phone and TV base columns.
            AppearanceStore.setGridDensity(context, AppearanceStore.GRID_AUTO)
            val phoneAuto = com.xanyme.app.ui.components.phoneGridColumns(400)
            val tvAuto = com.xanyme.app.ui.components.compactBaseColumns(1200)
            AppearanceStore.setGridDensity(context, AppearanceStore.GRID_COMPACT)
            assertTrue(com.xanyme.app.ui.components.phoneGridColumns(400) > phoneAuto)
            assertTrue(com.xanyme.app.ui.components.compactBaseColumns(1200) > tvAuto)
            AppearanceStore.setGridDensity(context, AppearanceStore.GRID_LARGE)
            assertTrue(com.xanyme.app.ui.components.phoneGridColumns(400) < phoneAuto)
            assertTrue(com.xanyme.app.ui.components.compactBaseColumns(1200) < tvAuto)

            // Default order leaves face-native Home row order untouched.
            AppearanceStore.resetHomeRowOrder(context)
            assertTrue(AppearanceStore.homeRowOrder.isEmpty())
            val native = listOf("upcoming", "genre:Action", "trending")
            assertEquals(native, AppearanceStore.orderHomeRows(native) { it })

            // Reordering moves the row and preserves unlisted rows (like genre rows) at the end.
            AppearanceStore.moveHomeRowUp(context, "trending")
            assertEquals("trending", AppearanceStore.effectiveHomeRowOrder.first())
            val sorted = AppearanceStore.orderHomeRows(native) { it }
            assertEquals(listOf("trending", "upcoming", "genre:Action"), sorted)

            // Seekbar OP/ED marker toggle persists cleanly.
            AppearanceStore.setSeekbarMarkers(context, false)
            assertFalse(AppearanceStore.seekbarMarkers)
            AppearanceStore.setSeekbarMarkers(context, true)
            assertTrue(AppearanceStore.seekbarMarkers)
        } finally {
            AppearanceStore.setGridDensity(context, prevDensity)
            AppearanceStore.setSeekbarMarkers(context, prevMarkers)
            AppearanceStore.resetHomeRowOrder(context)
            if (prevPreset != AppearanceStore.LOOK_CUSTOM) {
                AppearanceStore.applyLookPreset(context, prevPreset)
            } else {
                AppearanceStore.resetAppearance(context)
            }
        }
    }

    @Test
    fun phase1_subDelayAndStatsHudFormattersWork() {
        assertEquals("On time", com.xanyme.app.ui.screens.formatSubDelayLabel(0))
        assertEquals("+0.5s later", com.xanyme.app.ui.screens.formatSubDelayLabel(500))
        assertEquals("+9.0s later", com.xanyme.app.ui.screens.formatSubDelayLabel(9_000))
        assertEquals("-0.5s earlier", com.xanyme.app.ui.screens.formatSubDelayLabel(-500))

        val hud = com.xanyme.app.ui.screens.formatStatsHudText(
            streamInfo = "1080p · HEVC · 24 fps · AAC Stereo",
            bufferedAheadMs = 12_400L,
            droppedFrames = 3,
            decoderSoftware = false,
            decoderName = "c2.qti.hevc.decoder",
            host = "cdn.mytestsite.org"
        )
        assertTrue(hud.contains("1080p · HEVC · 24 fps · AAC Stereo"))
        assertTrue(hud.contains("Buffer: 12.4s · Dropped: 3 · c2.qti.hevc.decoder"))
        assertTrue(hud.contains("Host: cdn.mytestsite.org"))

        val fallbackHud = com.xanyme.app.ui.screens.formatStatsHudText(
            streamInfo = "",
            bufferedAheadMs = -500L,
            droppedFrames = -2,
            decoderSoftware = true
        )
        assertEquals("Buffer: 0.0s · Dropped: 0 · Software", fallbackHud)
        assertEquals("player_stats_hud", com.xanyme.app.ui.screens.PlayerPrefs.KEY_STATS_HUD)
    }
}
