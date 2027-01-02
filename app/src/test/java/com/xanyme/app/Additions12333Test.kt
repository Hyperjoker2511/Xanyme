package com.xanyme.app

import android.content.Context
import android.preference.PreferenceManager
import com.xanyme.app.data.Additions12333
import com.xanyme.app.data.PlaybackSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * 1.23.33 additions: data saver (quality cap over the
 * preferred-quality road the player already reads) and
 * the notifications state reader. The pure maths and
 * the persisted toggle round-trip are pinned here; the
 * Android settings page itself is the system's, so
 * only its state reader is exercised.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Additions12333Test {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        @Suppress("DEPRECATION")
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit().clear().commit()
        PlaybackSettings.setPreferredQuality(context, 1080)
    }

    @Test
    fun `cap is a legal preferred quality`() {
        assertTrue(
            Additions12333.CAP_QUALITY in
                PlaybackSettings.QUALITY_CHOICES
        )
    }

    @Test
    fun `effective quality caps only while on, never raises`() {
        assertEquals(
            480, Additions12333.effectiveQuality(1080, true)
        )
        assertEquals(
            480, Additions12333.effectiveQuality(720, true)
        )
        assertEquals(
            360, Additions12333.effectiveQuality(360, true)
        )
        assertEquals(
            1080, Additions12333.effectiveQuality(1080, false)
        )
        assertEquals(
            360, Additions12333.effectiveQuality(360, false)
        )
    }

    @Test
    fun `disable restores the saved pick`() {
        assertEquals(
            1080, Additions12333.qualityOnDisable(480, 1080)
        )
        assertEquals(
            720, Additions12333.qualityOnDisable(480, 720)
        )
        // Saved pick was already under the cap.
        assertEquals(
            360, Additions12333.qualityOnDisable(360, 360)
        )
    }

    @Test
    fun `disable keeps a newer manual pick`() {
        // Viewer raised Preferred quality to 720 while
        // data saver was on: turning it off must not
        // stomp that pick back to the remembered 1080.
        assertEquals(
            720, Additions12333.qualityOnDisable(720, 1080)
        )
        assertEquals(
            360, Additions12333.qualityOnDisable(360, 1080)
        )
    }

    @Test
    fun `disable with no saved pick keeps current`() {
        assertEquals(
            480, Additions12333.qualityOnDisable(480, 0)
        )
        assertEquals(
            480, Additions12333.qualityOnDisable(480, 999)
        )
    }

    @Test
    fun `toggle round trip caps then restores`() {
        assertFalse(Additions12333.isDataSaverOn(context))
        assertEquals(
            480, Additions12333.setDataSaver(context, true)
        )
        assertTrue(Additions12333.isDataSaverOn(context))
        assertEquals(
            480, PlaybackSettings.preferredQuality(context)
        )
        assertEquals(
            1080, Additions12333.setDataSaver(context, false)
        )
        assertFalse(Additions12333.isDataSaverOn(context))
        assertEquals(
            1080, PlaybackSettings.preferredQuality(context)
        )
    }

    @Test
    fun `enabling twice does not remember the cap`() {
        Additions12333.setDataSaver(context, true)
        Additions12333.setDataSaver(context, true)
        assertEquals(
            1080, Additions12333.setDataSaver(context, false)
        )
    }

    @Test
    fun `manual pick while on survives turning off`() {
        Additions12333.setDataSaver(context, true)
        PlaybackSettings.setPreferredQuality(context, 720)
        assertEquals(
            720, Additions12333.setDataSaver(context, false)
        )
        assertEquals(
            720, PlaybackSettings.preferredQuality(context)
        )
    }

    @Test
    fun `low pick is never raised by data saver`() {
        PlaybackSettings.setPreferredQuality(context, 360)
        assertEquals(
            360, Additions12333.setDataSaver(context, true)
        )
        assertEquals(
            360, Additions12333.setDataSaver(context, false)
        )
    }

    @Test
    fun `notifications state reader answers without crashing`() {
        // Robolectric's default: notifications enabled.
        // The contract is a real Boolean from the system
        // service, never an exception into Settings.
        Additions12333.notificationsEnabled(context)
    }
}
