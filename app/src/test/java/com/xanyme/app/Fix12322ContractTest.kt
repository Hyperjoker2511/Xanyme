package com.xanyme.app

import com.xanyme.app.data.HosterIdentity
import com.xanyme.app.data.StreamWalkPolicy
import com.xanyme.app.data.VideoLink
import com.xanyme.app.ui.screens.PLAYER_SETTINGS_GROUPS
import com.xanyme.app.ui.screens.ServerLinkQuality
import com.xanyme.app.ui.screens.ServerQualityAction
import com.xanyme.app.ui.screens.boostMbForPercent
import com.xanyme.app.ui.screens.firstFrameWatchdogDue
import com.xanyme.app.ui.screens.knownMasterGroups
import com.xanyme.app.ui.screens.normalizePlayerSheetDoor
import com.xanyme.app.ui.screens.planServerQualities
import com.xanyme.app.ui.screens.playerSheetSectionsForDoor
import com.xanyme.app.ui.screens.seekFractionForX
import com.xanyme.app.ui.screens.swipeLevelFraction
import com.xanyme.app.ui.screens.unifiedVolumeFraction
import com.xanyme.app.ui.screens.unifiedVolumeGainMb
import com.xanyme.app.ui.screens.unifiedVolumePlayerFraction
import com.xanyme.app.ui.screens.videoLinkServerName
import com.xanyme.app.ui.screens.volumeLevelForPercent
import com.xanyme.app.ui.screens.volumePercent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1.23.22 integration gates: five tabs (Quality
 * inside Server, no Quality tab), one 0-200%
 * volume (player leg + LoudnessEnhancer gain on
 * the real audio session, MODIFY_AUDIO_SETTINGS
 * declared), the custom seek strip hit area,
 * master expansion with no 1080 label gate wired
 * on Server-tab open, failed-server verdict
 * fields, first-frame/prepare/watchdog/pin
 * wiring, version 153 / 1.23.22. Pure helpers
 * driven directly; Compose/Android wiring is
 * source-traced. Device proof still owed.
 */
class Fix12322ContractTest {

    private fun src(path: String): String {
        val roots = listOf(
            File("app/src/main/java"),
            File("src/main/java")
        )
        val root = roots.firstOrNull { it.exists() }
            ?: roots[0]
        return File(root, path).readText()
    }

    private fun mainFile(path: String): String {
        val roots = listOf(
            File("app/src/main"),
            File("src/main")
        )
        val root = roots.firstOrNull { it.exists() }
            ?: roots[0]
        return File(root, path).readText()
    }

    @Test
    fun eightGroupsNoServerTab() {
        assertEquals(
            listOf(
                "Playback", "Quality", "Audio",
                "Subtitles", "Gestures & seek",
                "Player layout", "Speed", "Advanced"
            ),
            PLAYER_SETTINGS_GROUPS.map { it.second }
        )
        assertFalse(
            PLAYER_SETTINGS_GROUPS.any {
                it.second == "Server"
            }
        )
        // Old Quality doors land in Quality, still
        // reporting the "server" door string.
        assertEquals(
            "server", normalizePlayerSheetDoor("quality")
        )
        assertEquals(
            listOf("quality"),
            playerSheetSectionsForDoor("quality")
        )
        assertEquals(
            "player", normalizePlayerSheetDoor(null)
        )
        val panels = src(
            "com/xanyme/app/ui/screens/PlayerPanels.kt"
        )
        assertTrue(panels.contains("Choose video quality"))
        assertFalse(panels.contains("PlayerSheetSwitcher"))
    }

    @Test
    fun volumeZeroToTwoHundred() {
        // Panel percent <-> legs.
        assertEquals(0, volumePercent(0f, 0))
        assertEquals(100, volumePercent(1f, 0))
        assertEquals(150, volumePercent(1f, 300))
        assertEquals(200, volumePercent(1f, 600))
        assertEquals(0.5f, volumeLevelForPercent(50))
        assertEquals(1f, volumeLevelForPercent(200))
        assertEquals(0, boostMbForPercent(100))
        assertEquals(600, boostMbForPercent(200))
        // Swipe fraction <-> legs, +6 dB ceiling.
        assertEquals(0, unifiedVolumeGainMb(1f))
        assertEquals(300, unifiedVolumeGainMb(1.5f))
        assertEquals(600, unifiedVolumeGainMb(2f))
        assertEquals(
            1f, unifiedVolumePlayerFraction(2f), 0.001f
        )
        assertEquals(
            2f, unifiedVolumeFraction(1f, 600), 0.001f
        )
        // Volume swipe ceiling 2f, HUD reads /2.
        assertEquals(
            2f,
            swipeLevelFraction(
                1f, -1400f, 1000f, maxFraction = 2f
            ),
            0.001f
        )
        val panels = src(
            "com/xanyme/app/ui/screens/PlayerPanels.kt"
        )
        assertTrue(panels.contains("maxFraction = 2f"))
        assertTrue(panels.contains("lastVol / 2f"))
        assertTrue(
            panels.contains("fun VolumePercentControl(")
        )
        assertTrue(panels.contains("valueRange = 0f..200f"))
    }

    @Test
    fun loudnessEnhancerSessionAttachAndPermission() {
        val manifest = mainFile("AndroidManifest.xml")
        assertTrue(
            manifest.contains(
                "android.permission.MODIFY_AUDIO_SETTINGS"
            )
        )
        val player = src(
            "com/xanyme/app/ui/screens/PlayerScreen.kt"
        )
        // Attaches when the real session id arrives,
        // never built on session 0 at composition.
        assertTrue(player.contains("onAudioSessionIdChanged"))
        assertTrue(player.contains("fun attachVolumeBoost("))
        assertTrue(
            player.contains(
                "android.media.audiofx.LoudnessEnhancer("
            )
        )
        assertTrue(player.contains("if (sessionId == 0) return"))
        // Failure is told, not swallowed.
        assertTrue(
            player.contains("Volume boost isn't available")
        )
    }

    @Test
    fun seekHitArea() {
        assertEquals(0f, seekFractionForX(0f, 1000f), 0.001f)
        assertEquals(
            0.5f, seekFractionForX(500f, 1000f), 0.001f
        )
        assertEquals(1f, seekFractionForX(1400f, 1000f), 0.001f)
        val player = src(
            "com/xanyme/app/ui/screens/PlayerScreen.kt"
        )
        val strip = player
            .substringAfter("Custom seek strip (1.23.22")
            .substringBefore("Scrub time bubble")
        // 60dp hit centred on the track, floored 56dp.
        assertTrue(strip.contains(".coerceIn(56f, 64f).dp"))
        assertTrue(strip.contains(".height(seekHitDp)"))
        assertTrue(strip.contains(".height(5.dp)"))
        // Tap seeks on down; drag seeks on release;
        // the down never falls through to double-tap.
        assertTrue(strip.contains("down.consume()"))
        assertTrue(strip.contains("seekToFraction(frac)"))
        assertFalse(strip.contains("onValueChange"))
        assertTrue(
            player.contains("Bottom band owns its touches")
        )
    }

    @Test
    fun expandAutoMasterNo1080LabelGate() {
        val bridge = src(
            "com/xanyme/app/data/ExtensionBridge.kt"
        )
        val expand = bridge.substringAfter(
            "private fun expandAutoMaster("
        )
        // A stated resolution / "1080p" title never
        // refuses expansion; the playlist decides.
        assertFalse(expand.contains("video.resolution != null"))
        assertFalse(expand.contains("1080"))
        // Rows play the master, never a bare variant.
        assertFalse(expand.contains("videoUrl ="))
        assertTrue(bridge.contains("fun expandKnownMasters("))
        assertTrue(bridge.contains("fun masterPinFor("))
        // A playlist 429 is seen and stops the pass.
        assertTrue(expand.contains("fetched.httpStatus == 429"))
        assertTrue(expand.contains("rateLimited = true"))
    }

    @Test
    fun serverTabOpenExpansionWiring() {
        val player = src(
            "com/xanyme/app/ui/screens/PlayerScreen.kt"
        )
        // Wired in the UI, off the main thread, only
        // beside a rendered first frame.
        assertTrue(
            player.contains(
                "ExtensionBridge.expandKnownMasters("
            )
        )
        assertTrue(player.contains("knownMasterGroups("))
        assertTrue(player.contains("withContext(Dispatchers.IO)"))
        val effect = player
            .substringAfter(
                "servingSourceId, servingEpisodeUrl,\n" +
                    "        firstFrameRendered"
            )
            .substringBefore("FILLER badge")
        assertTrue(effect.contains("firstFrameRendered"))
        assertTrue(effect.contains("sheetDoor == \"server\""))
        assertTrue(effect.contains("mergeIncomingLinks("))
        // Rate-limited: stop, plain wait, and the
        // expansion road offers no Unlock/retry.
        assertTrue(effect.contains("outcome.second"))
        assertTrue(
            effect.contains("Server asked us to wait")
        )
        assertFalse(effect.contains("unlockPending"))
        assertFalse(effect.contains("fetchRemaining"))
    }

    @Test
    fun knownGroupsPlayingFirstSkipsExpanded() {
        val hoster = HosterIdentity(
            "Megaplay", "Megaplay", "Japanese", "soft"
        )
        val playing = VideoLink(
            url = "https://cdn.example.com/master.m3u8",
            quality = "Megaplay 1080p",
            resolution = 1080, hoster = hoster
        )
        val other = VideoLink(
            url = "https://other.example.com/master.m3u8",
            quality = "Swift 720p", resolution = 720
        )
        val pinRow = playing.copy(
            quality = "Megaplay 720p", resolution = 720,
            hasMasterPin = true, masterPinHeight = 720
        )
        val groups = knownMasterGroups(
            listOf(other, playing), currentIndex = 1
        )
        // Playing server first, playing link first.
        assertEquals(2, groups.size)
        assertEquals("Megaplay", groups[0].serverLabel)
        assertEquals(playing, groups[0].links.first())
        // Already-expanded master: stated row and pin
        // row both stay out of the next pass.
        assertTrue(
            knownMasterGroups(
                listOf(playing, pinRow), currentIndex = 0
            ).isEmpty()
        )
        // Auto row names its own server, never a
        // separate "… Auto" block.
        assertEquals(
            "Megaplay",
            videoLinkServerName(
                playing.copy(
                    quality = "Megaplay Auto",
                    resolution = null,
                    hoster = HosterIdentity()
                )
            )
        )
    }

    @Test
    fun masterAutoRowPlansAsAuto() {
        val planned = planServerQualities(
            links = listOf(
                ServerLinkQuality(1080, 0, true),
                ServerLinkQuality(720, 1, false),
                ServerLinkQuality(
                    null, 2, false, isMasterAuto = true
                )
            ),
            variants = emptyList()
        )
        assertEquals(
            listOf("Auto", "1080p", "720p"),
            planned.map { it.label }
        )
        assertEquals(
            ServerQualityAction.AUTO_LINK,
            planned[0].action
        )
        // Auto plays the Auto pin row itself (pin
        // cleared), never the best height row.
        assertEquals(2, planned[0].linkIndex)
        assertTrue(planned[1].selected)
    }

    @Test
    fun failedVerdictFields() {
        val p = StreamWalkPolicy
        val limited = p.classifyFailedServer(
            "HTTP error 429"
        )
        assertEquals(StreamWalkPolicy.ServerFault.SERVER, limited.fault)
        assertEquals(429, limited.httpStatus)
        assertFalse(limited.retryable)
        assertFalse(limited.neverAsked)
        assertFalse(limited.unlockAllowed)
        assertTrue(limited.shortReason.contains("wait"))
        val neverAsked = p.classifyFailedServer(
            "", asked = false
        )
        assertEquals(StreamWalkPolicy.ServerFault.OURS, neverAsked.fault)
        assertTrue(neverAsked.neverAsked)
        assertTrue(neverAsked.retryable)
        assertFalse(neverAsked.unlockAllowed)
        // 403: headers stated decides whose fault
        // and whether Unlock may be offered.
        val refused = p.classifyFailedServer(
            "HTTP error 403", headersStated = true
        )
        assertEquals(StreamWalkPolicy.ServerFault.SERVER, refused.fault)
        assertTrue(refused.unlockAllowed)
        val ours = p.classifyFailedServer(
            "HTTP error 403", headersStated = false
        )
        assertEquals(StreamWalkPolicy.ServerFault.OURS, ours.fault)
        assertFalse(ours.unlockAllowed)
    }

    @Test
    fun firstFramePrepareWatchdogPinWiring() {
        val player = src(
            "com/xanyme/app/ui/screens/PlayerScreen.kt"
        )
        // Prepare leg + first-frame signal.
        assertTrue(player.contains("noteAttemptStage("))
        assertTrue(player.contains("\"prepare\""))
        assertTrue(
            player.contains("ExtensionBridge.noteFirstFrame(")
        )
        assertTrue(player.contains("bufferedAheadMs ="))
        assertTrue(player.contains("fromDrain ="))
        // Watchdog: 10s nothing advancing, 20s
        // advancing, rendered/fired always clear.
        assertEquals(
            10_000L, StreamWalkPolicy.FIRST_FRAME_WATCHDOG_MS
        )
        assertTrue(
            firstFrameWatchdogDue(
                10_000L, false, false, advancing = false
            )
        )
        assertFalse(
            firstFrameWatchdogDue(
                10_000L, false, false, advancing = true
            )
        )
        assertTrue(
            firstFrameWatchdogDue(
                20_000L, false, false, advancing = true
            )
        )
        assertTrue(player.contains("advancing = exoPlayer.isPlaying"))
        // Pin: stamped at conversion, effective
        // height at play, manual pick remembers it.
        val logic = src(
            "com/xanyme/app/ui/screens/PlayerLogic.kt"
        )
        assertTrue(logic.contains("masterPinFor(this)"))
        assertTrue(player.contains("effectiveVariantHeight"))
        assertTrue(player.contains("link.hasMasterPin"))
        assertTrue(player.contains("link.masterPinHeight ?: 0"))
    }

    @Test
    fun versionPin() {
        val gradle = listOf(
            File("app/build.gradle.kts"),
            File("build.gradle.kts")
        ).first { it.exists() }.readText()
        assertTrue(gradle.contains("versionCode = 157"))
        assertTrue(
            gradle.contains("versionName = \"1.23.26\"")
        )
    }
}
