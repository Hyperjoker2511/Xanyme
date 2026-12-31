package com.xanyme.app

import com.xanyme.app.ui.screens.seekFractionForX
import com.xanyme.app.ui.screens.unifiedVolumeFraction
import com.xanyme.app.ui.screens.unifiedVolumeGainMb
import com.xanyme.app.ui.screens.unifiedVolumePlayerFraction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1.23.22: ONE volume 0-200% (player leg at/below
 * 100%, LoudnessEnhancer gain to +6 dB at 200%) and
 * the phone custom seek strip geometry. Pure mapping
 * driven directly; Compose/Android wiring is
 * source-traced. Device proof still owed — nothing
 * here claims the enhancer sounds louder on a phone.
 */
class UnifiedVolumeSeekTest {

    private fun mainRoot(): File {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        return roots.firstOrNull { it.exists() } ?: roots[0]
    }

    private fun player(): String =
        File(mainRoot(), "ui/screens/PlayerScreen.kt")
            .readText()

    @Test
    fun gainLegIsZeroToPlusSixDb() {
        assertEquals(0, unifiedVolumeGainMb(0f))
        assertEquals(0, unifiedVolumeGainMb(0.5f))
        assertEquals(0, unifiedVolumeGainMb(1f))
        assertEquals(300, unifiedVolumeGainMb(1.5f))
        assertEquals(600, unifiedVolumeGainMb(2f))
        // Clamped, never past +6 dB.
        assertEquals(600, unifiedVolumeGainMb(3f))
        assertEquals(0, unifiedVolumeGainMb(Float.NaN))
    }

    @Test
    fun playerLegCapsAtFull() {
        assertEquals(0f, unifiedVolumePlayerFraction(0f), 0.001f)
        assertEquals(0.5f, unifiedVolumePlayerFraction(0.5f), 0.001f)
        assertEquals(1f, unifiedVolumePlayerFraction(1f), 0.001f)
        assertEquals(1f, unifiedVolumePlayerFraction(2f), 0.001f)
        assertEquals(1f, unifiedVolumePlayerFraction(Float.NaN), 0.001f)
    }

    @Test
    fun legsReadBackAsOneVolume() {
        // Default 100%: full player leg, no gain.
        assertEquals(1f, unifiedVolumeFraction(1f, 0), 0.001f)
        assertEquals(0.5f, unifiedVolumeFraction(0.5f, 0), 0.001f)
        assertEquals(1.5f, unifiedVolumeFraction(1f, 300), 0.001f)
        assertEquals(2f, unifiedVolumeFraction(1f, 600), 0.001f)
        // Legacy +10 dB caps at the 200% ceiling.
        assertEquals(2f, unifiedVolumeFraction(1f, 1000), 0.001f)
        assertEquals(1f, unifiedVolumeFraction(Float.NaN, 0), 0.001f)
        // Swipe fraction -> legs -> fraction round-trips.
        for (frac in listOf(0f, 0.25f, 0.73f, 1f, 1.37f, 2f)) {
            val leg = unifiedVolumePlayerFraction(frac)
            val gain = unifiedVolumeGainMb(frac)
            assertEquals(
                frac, unifiedVolumeFraction(leg, gain), 0.01f
            )
        }
    }

    @Test
    fun seekFractionClampsToStrip() {
        assertEquals(0f, seekFractionForX(0f, 1000f), 0.001f)
        assertEquals(0.5f, seekFractionForX(500f, 1000f), 0.001f)
        assertEquals(1f, seekFractionForX(1000f, 1000f), 0.001f)
        assertEquals(1f, seekFractionForX(1400f, 1000f), 0.001f)
        assertEquals(0f, seekFractionForX(-50f, 1000f), 0.001f)
        assertEquals(0f, seekFractionForX(10f, 0f), 0.001f)
    }

    @Test
    fun boostAttachesOnSessionChange() {
        val text = player()
        // Re-attach road exists; the old build-on-session-0
        // shape (enhancer constructed straight from
        // exoPlayer.audioSessionId at composition) is gone.
        assertTrue(text.contains("onAudioSessionIdChanged"))
        assertTrue(text.contains("attachVolumeBoost("))
        assertTrue(
            text.contains(
                "android.media.audiofx.LoudnessEnhancer(\n" +
                    "                0, sessionId"
            )
        )
        // Failure is surfaced, not swallowed.
        assertTrue(text.contains("surfaceVolumeBoostFailure"))
        assertTrue(
            text.contains("Volume boost isn't available")
        )
        // One road for swipe + panel.
        assertTrue(text.contains("fun applyUnifiedVolume("))
        assertTrue(
            text.contains("applyUnifiedVolume(fraction, commit)")
        )
    }

    @Test
    fun manifestDeclaresModifyAudioSettings() {
        val manifest = listOf(
            File("app/src/main/AndroidManifest.xml"),
            File("src/main/AndroidManifest.xml")
        ).firstOrNull { it.exists() }
        assertTrue(manifest != null)
        assertTrue(
            manifest!!.readText().contains(
                "android.permission.MODIFY_AUDIO_SETTINGS"
            )
        )
    }

    @Test
    fun phoneSeekStripGeometryAndGestures() {
        val text = player()
        // 60dp hit centred on the track, floored 56dp;
        // 5dp track; 19dp thumb, 24dp pressed.
        assertTrue(text.contains(".coerceIn(56f, 64f).dp"))
        assertTrue(text.contains(".height(5.dp)"))
        assertTrue(text.contains(".coerceIn(18f, 22f).dp"))
        assertTrue(text.contains("24.dp"))
        // Tap seeks on finger down; scrubbing (auto-hide
        // pause) is set on the same down.
        val strip = text
            .substringAfter("Custom seek strip (1.23.22")
            .substringBefore("Seek-bar markers")
        assertTrue(strip.contains("down.consume()"))
        assertTrue(strip.contains("seekScrubbing = true"))
        assertTrue(strip.contains("seekToFraction(frac)"))
        // Bottom band consumes fall-through touches and
        // the show-tap disarms double-tap.
        assertTrue(text.contains("Bottom band owns its touches"))
        assertTrue(text.contains("doubleTapRearmAtMs"))
        assertTrue(
            text.contains("doubleTapEnabled = !loading &&")
        )
        // Auto-hide still gated on not scrubbing.
        assertTrue(text.contains("!seekScrubbing"))
    }
}
