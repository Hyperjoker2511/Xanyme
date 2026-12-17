package com.xanyme.app

import com.xanyme.app.ui.components.phoneAdaptiveFor
import com.xanyme.app.ui.components.phoneGridColumns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Any-phone adaptive tiers: the owner's main phone
 * (~411x915dp, fontScale 1) must stay on the shipped sizes,
 * a small/short phone compacts, and font growth is capped
 * so rows cannot outgrow their cards.
 */
class PhoneAdaptiveTest {

    @Test
    fun mainPhoneStaysNormal() {
        val ad = phoneAdaptiveFor(411, 915, 1f)
        assertEquals(0, ad.tier)
        assertEquals(1f, ad.scale, 0f)
        assertEquals(20f, ad.gutter.value, 0f)
        assertEquals(66f, ad.navHeight.value, 0f)
        assertEquals(1f, ad.cappedFontScale, 0f)
    }

    @Test
    fun smallPhoneCompacts() {
        // ~360x640dp, the other-phone class.
        val ad = phoneAdaptiveFor(360, 640, 1f)
        assertEquals(1, ad.tier)
        assertTrue(ad.scale < 1f)
        assertEquals(16f, ad.gutter.value, 0f)
        assertEquals(60f, ad.navHeight.value, 0f)
    }

    @Test
    fun verySmallOrShortPhoneCompactsMore() {
        assertEquals(2, phoneAdaptiveFor(320, 640, 1f).tier)
        assertEquals(2, phoneAdaptiveFor(411, 560, 1f).tier)
        // Landscape phone: wide but short.
        assertEquals(2, phoneAdaptiveFor(800, 360, 1f).tier)
    }

    @Test
    fun largeFontCompactsAndCaps() {
        val ad = phoneAdaptiveFor(411, 915, 1.3f)
        assertEquals(1, ad.tier)
        assertEquals(1.15f, ad.cappedFontScale, 0f)
        // Even a huge font on a big phone is capped.
        val huge = phoneAdaptiveFor(480, 1000, 2f)
        assertTrue(huge.cappedFontScale <= 1.15f)
    }

    @Test
    fun gridColumnsCapCardGrowth() {
        assertEquals(3, phoneGridColumns(320))
        assertEquals(3, phoneGridColumns(411))
        assertEquals(4, phoneGridColumns(480))
        assertEquals(5, phoneGridColumns(600))
        assertEquals(6, phoneGridColumns(840))
    }
}
