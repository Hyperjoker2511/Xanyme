package com.xanyme.app

import androidx.media3.common.MimeTypes
import com.xanyme.app.data.StreamTyping
import com.xanyme.app.data.VideoLink
import com.xanyme.app.ui.screens.PlaybackIntent
import com.xanyme.app.ui.screens.buildAudioMediaItem
import com.xanyme.app.ui.screens.buildVideoMediaItem
import com.xanyme.app.ui.screens.mergeManualQualityIntent
import com.xanyme.app.ui.screens.perShowTrackPrefsKey
import com.xanyme.app.ui.screens.playbackIntentDivergenceNote
import com.xanyme.app.ui.screens.upsertIntentAudio
import com.xanyme.app.ui.theme.AppearanceStore
import com.xanyme.app.ui.theme.MotionMode
import com.xanyme.app.ui.theme.MotionPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Owner proof round: (1) the loading spinner stood still
 * (Reduced/Off/weak drew a static arc — read as frozen);
 * (2) some sources (AnimeX named) showed "link format
 * wasn't recognised — retrying it as a stream" then
 * played — hidden HLS must retry silently and be learned
 * by host+path-shape; (3) remembered audio/quality/
 * subtitle choices must survive failover and the
 * FORCE_HLS retry, and an audio-only pick must be
 * remembered per-show. Pure seams driven directly;
 * player wiring source-traced; device proof still owed.
 */
@RunWith(RobolectricTestRunner::class)
class SpinnerHiddenHlsIntentContractTest {

    @Before
    fun clearLearned() =
        StreamTyping.clearLearnedHlsForTest()

    @After
    fun clearLearnedAfter() =
        StreamTyping.clearLearnedHlsForTest()

    private fun mainRoot(): File {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        return roots.firstOrNull { it.exists() } ?: roots[0]
    }

    private fun src(path: String): String =
        File(mainRoot(), path).readText()

    // ---- 1. Spinner always turns ---------------------------

    @Test
    fun spinnerAnimatesInEveryModeAndTier() {
        // Auto/On/Reduced/Off as the viewer picks them,
        // strong and weak (weak TV + weak phone alike).
        val picks = listOf(
            AppearanceStore.ANIMATIONS_AUTO,
            AppearanceStore.ANIMATIONS_ON,
            AppearanceStore.ANIMATIONS_REDUCED,
            AppearanceStore.ANIMATIONS_OFF
        )
        for (pick in picks) {
            for (weak in listOf(false, true)) {
                for (systemOff in listOf(false, true)) {
                    val mode = MotionPolicy.resolveMode(
                        pick, systemOff, weak
                    )
                    assertTrue(
                        "spinner must animate: pick=$pick " +
                            "weak=$weak systemOff=$systemOff",
                        MotionPolicy.spinnerAlwaysAnimates(
                            mode, weak
                        )
                    )
                }
            }
        }
        // Modes still feel different: only On+strong gets
        // the full Material spinner; the rest turn calm.
        assertEquals(
            MotionPolicy.SpinnerStyle.Full,
            MotionPolicy.spinnerStyle(MotionMode.On, false)
        )
        assertEquals(
            MotionPolicy.SpinnerStyle.Calm,
            MotionPolicy.spinnerStyle(MotionMode.On, true)
        )
        assertEquals(
            MotionPolicy.SpinnerStyle.Calm,
            MotionPolicy.spinnerStyle(MotionMode.Reduced, false)
        )
        assertEquals(
            MotionPolicy.SpinnerStyle.Calm,
            MotionPolicy.spinnerStyle(MotionMode.Off, true)
        )
        // Decorative loops stay gated — only the spinner
        // is exempt.
        assertFalse(MotionPolicy.loopAllowed(MotionMode.Reduced))
        assertFalse(MotionPolicy.loopAllowed(MotionMode.Off))
    }

    @Test
    fun spinnerWiringTurnsAndClearsAtReady() {
        val motion = src("ui/theme/Motion.kt")
        val indicator = motion.substringAfter(
            "fun MotionProgressIndicator"
        ).substringBefore("fun MotionSwitch")
        assertTrue(indicator.contains("rememberInfiniteTransition"))
        assertTrue(indicator.contains("rotationZ"))
        // No still-arc branch remains.
        assertFalse(indicator.contains("loopAllowed"))
        val player = src("ui/screens/PlayerScreen.kt")
        // prepare raises it (silent retry/failover gap is
        // never a frozen frame); ready and error clear it.
        assertTrue(player.contains("buffering = true"))
        val ready = player.substringAfter(
            "if (state == Player.STATE_READY)"
        ).substringBefore("if (state == Player.STATE_ENDED)")
        assertTrue(ready.contains("buffering = false"))
        assertTrue(ready.contains("learnHls"))
    }

    // ---- 2. Hidden HLS: silent, learned, bounded -----------

    @Test
    fun hiddenHlsRetryOnlyForUndeclaredFormats() {
        assertTrue(
            StreamTyping.hiddenHlsRetryEligible(
                "https://cdn.example.com/watch/abc123/stream"
            )
        )
        // Explicit progressive / DASH / HLS are protected.
        assertFalse(
            StreamTyping.hiddenHlsRetryEligible(
                "https://cdn.example.com/movie.mp4"
            )
        )
        assertFalse(
            StreamTyping.hiddenHlsRetryEligible(
                "https://cdn.example.com/audio/dub.mp3"
            )
        )
        assertFalse(
            StreamTyping.hiddenHlsRetryEligible(
                "https://cdn.example.com/manifest.mpd"
            )
        )
        assertFalse(
            StreamTyping.hiddenHlsRetryEligible(
                "https://cdn.example.com/master.m3u8"
            )
        )
        assertFalse(
            StreamTyping.hiddenHlsRetryEligible(
                "https://cdn.example.com/stream?mime=hls"
            )
        )
    }

    @Test
    fun learnedShapeTypesNextEpisodeUpFront() {
        val ep1 =
            "https://cdn.example.com/watch/9f31ac77aa/stream" +
                "?token=SECRET1"
        val ep2 =
            "https://cdn.example.com/watch/51bd09e2cc/stream" +
                "?token=SECRET2"
        assertNull(
            StreamTyping.mimeFor(
                ep1, StreamTyping.MimeOverride.AUTO
            )
        )
        assertTrue(StreamTyping.learnHls(ep1))
        // Same host+shape, fresh token: typed HLS up front,
        // no probe, and the key holds no token.
        assertTrue(StreamTyping.isLearnedHls(ep2))
        assertEquals(
            MimeTypes.APPLICATION_M3U8,
            StreamTyping.mimeFor(
                ep2, StreamTyping.MimeOverride.AUTO
            )
        )
        assertFalse(
            StreamTyping.learnedHlsKey(ep1)
                .orEmpty().contains("SECRET")
        )
        val item = buildVideoMediaItem(
            VideoLink(url = ep2, quality = "Auto")
        )
        assertEquals(
            MimeTypes.APPLICATION_M3U8,
            item.localConfiguration?.mimeType
        )
        // A different shape on the same host is not typed.
        assertFalse(
            StreamTyping.isLearnedHls(
                "https://cdn.example.com/other/9f31ac77aa/x"
            )
        )
        // Eviction: the lesson is gone, retry eligible again.
        StreamTyping.forgetHls(ep2)
        assertFalse(StreamTyping.isLearnedHls(ep1))
        assertTrue(StreamTyping.hiddenHlsRetryEligible(ep1))
    }

    @Test
    fun learnedShapeNeverOverridesExplicitFormats() {
        val hidden =
            "https://cdn.example.com/watch/9f31ac77aa/stream"
        assertTrue(StreamTyping.learnHls(hidden))
        // Same shape but stated progressive/DASH: explicit
        // wins, the lesson never retypes it.
        val mp4 =
            "https://cdn.example.com/watch/51bd09e2cc/movie.mp4"
        assertNull(
            StreamTyping.mimeFor(
                mp4, StreamTyping.MimeOverride.AUTO
            )
        )
        assertFalse(StreamTyping.learnHls(mp4))
        val mpd =
            "https://cdn.example.com/watch/51bd09e2cc/manifest.mpd"
        assertEquals(
            MimeTypes.APPLICATION_MPD,
            StreamTyping.mimeFor(
                mpd, StreamTyping.MimeOverride.AUTO
            )
        )
        // Separate audio: progressive stays progressive even
        // under FORCE_HLS; extension-less audio learns too.
        val mp3 = buildAudioMediaItem(
            "https://cdn.example.com/dub.mp3",
            StreamTyping.MimeOverride.FORCE_HLS
        )
        assertNull(mp3.localConfiguration?.mimeType)
        // Loopback/proxy hosts never teach.
        assertFalse(
            StreamTyping.learnHls(
                "http://127.0.0.1:8080/watch/9f31ac77aa/stream"
            )
        )
    }

    @Test
    fun learnedCacheIsBounded() {
        repeat(StreamTyping.LEARNED_HLS_MAX + 25) { i ->
            StreamTyping.learnHls(
                "https://host$i.example.com/watch/stream"
            )
        }
        assertEquals(
            StreamTyping.LEARNED_HLS_MAX,
            StreamTyping.learnedHlsSizeForTest()
        )
        // Eldest lessons aged out; the newest remain.
        assertFalse(
            StreamTyping.isLearnedHls(
                "https://host0.example.com/watch/stream"
            )
        )
        assertTrue(
            StreamTyping.isLearnedHls(
                "https://host${StreamTyping.LEARNED_HLS_MAX + 24}" +
                    ".example.com/watch/stream"
            )
        )
    }

    @Test
    fun hiddenHlsRetryIsSilentInPlayer() {
        val player = src("ui/screens/PlayerScreen.kt")
        assertFalse(player.contains("wasn't recognised"))
        assertFalse(player.contains("retrying it as a stream"))
        assertTrue(player.contains("hiddenHlsRetryEligible"))
        assertTrue(player.contains("forgetHls"))
        assertTrue(player.contains("failedWasLearnedHls"))
    }

    // ---- 3. Remembered intent protected --------------------

    @Test
    fun audioOnlyPickKeysPerShowSafely() {
        // AniList: shipped key byte-exact, however the
        // identity arrives.
        assertEquals(
            "player_audio_pref_123",
            perShowTrackPrefsKey("audio", 123, null, "Show")
        )
        assertEquals(
            "player_audio_pref_123",
            perShowTrackPrefsKey(
                "audio", null, "anilist:123", "Show"
            )
        )
        // Source-only: stable per show, distinct per show.
        val a = perShowTrackPrefsKey(
            "audio", null, "source:7:/anime/frieren", "Frieren"
        )
        val b = perShowTrackPrefsKey(
            "audio", null, "source:7:/anime/other", "Other"
        )
        assertEquals(
            a,
            perShowTrackPrefsKey(
                "audio", null,
                "source:7:/anime/frieren", "Frieren"
            )
        )
        assertNotEquals(a, b)
        assertNotEquals(
            a,
            perShowTrackPrefsKey(
                "sub", null,
                "source:7:/anime/frieren", "Frieren"
            )
        )
        // No safe identity: no shared bucket.
        assertNull(
            perShowTrackPrefsKey("audio", null, null, "  ")
        )
        // Title fallback still keys.
        assertTrue(
            perShowTrackPrefsKey("audio", null, null, "Frieren")
                != null
        )
    }

    @Test
    fun intentAudioUpsertNeverErases() {
        val intent = PlaybackIntent(
            type = "dub", server = "Reanime",
            resolution = 1080, audioLang = "Hindi",
            subtitleMode = "off"
        )
        // Blank/unnamed track: unchanged.
        assertEquals(intent, upsertIntentAudio(intent, null))
        assertEquals(intent, upsertIntentAudio(intent, "  "))
        // Manual pick: only the audio field moves.
        val updated = upsertIntentAudio(intent, "English")
        assertEquals("English", updated?.audioLang)
        assertEquals("dub", updated?.type)
        assertEquals("Reanime", updated?.server)
        assertEquals(1080, updated?.resolution)
        assertEquals("off", updated?.subtitleMode)
        // No intent: audio-only pick does not fabricate one.
        assertNull(upsertIntentAudio(null, "Hindi"))
    }

    @Test
    fun qualityPickMergeProtectsAudioAndSubtitle() {
        val existing = PlaybackIntent(
            type = "dub", server = "Old", resolution = 720,
            audioLang = "Hindi",
            subtitleMode = "off", subtitleLang = ""
        )
        // Fresh Soft row derives orig + auto subs: the
        // remembered Hindi audio and Off survive.
        val fresh = PlaybackIntent(
            type = "soft", server = "New", resolution = 1080,
            audioLang = "orig",
            subtitleMode = "auto", subtitleLang = "English"
        )
        val merged = mergeManualQualityIntent(
            existing, fresh,
            manualAudioThisSession = false,
            manualSubtitleThisSession = false
        )
        assertEquals("soft", merged.type)
        assertEquals("New", merged.server)
        assertEquals(1080, merged.resolution)
        assertEquals("Hindi", merged.audioLang)
        assertEquals("off", merged.subtitleMode)
        // Fresh Hard row derives "hard" from its type
        // alone: a remembered Off with no deliberate
        // session subtitle pick survives it (burned-in
        // subtitles must not resurrect over Off), and
        // the remembered audio still survives too.
        val hardFresh = fresh.copy(
            type = "hard", subtitleMode = "hard",
            subtitleLang = "English"
        )
        val hardMerged = mergeManualQualityIntent(
            existing, hardFresh,
            manualAudioThisSession = false,
            manualSubtitleThisSession = false
        )
        assertEquals("hard", hardMerged.type)
        assertEquals("off", hardMerged.subtitleMode)
        assertEquals("", hardMerged.subtitleLang)
        assertEquals("Hindi", hardMerged.audioLang)
        // A deliberate session subtitle pick wins over
        // the remembered Off even on a Hard row.
        assertEquals(
            "hard",
            mergeManualQualityIntent(
                existing, hardFresh,
                manualAudioThisSession = false,
                manualSubtitleThisSession = true
            ).subtitleMode
        )
        // Deliberate session picks win outright.
        val deliberate = mergeManualQualityIntent(
            existing, fresh,
            manualAudioThisSession = true,
            manualSubtitleThisSession = true
        )
        assertEquals("orig", deliberate.audioLang)
        assertEquals("auto", deliberate.subtitleMode)
        // No existing intent: fresh stands.
        assertEquals(
            fresh,
            mergeManualQualityIntent(null, fresh, false, false)
        )
    }

    @Test
    fun divergenceNoteNeverReadsYourChoiceTwice() {
        val audioOnly = PlaybackIntent(audioLang = "Hindi")
        assertNull(
            playbackIntentDivergenceNote(
                audioOnly,
                VideoLink(
                    url = "https://cdn.example/x.m3u8",
                    quality = "Hard sub 1080p",
                    subType = "hard", resolution = 1080
                ),
                "hard"
            )
        )
    }

    @Test
    fun failoverAndForceHlsNeverWriteIntent() {
        val player = src("ui/screens/PlayerScreen.kt")
        // persistPlaybackIntent is called only from the
        // manual roads (Quality pick merge, audio/subtitle
        // upserts, proved-type fill) — count the call
        // sites so a failover/retry write cannot sneak in.
        val calls = Regex("persistPlaybackIntent\\(")
            .findAll(player).count()
        // Definition + merge + audio + subtitle + type fill.
        assertEquals(5, calls)
        val error = player.substringAfter(
            "override fun onPlayerError"
        ).substringBefore("playerListenerRef = listener")
        assertFalse(error.contains("persistPlaybackIntent"))
        assertFalse(error.contains("playbackIntent ="))
    }
}
