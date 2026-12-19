package com.xanyme.app

import com.xanyme.app.ui.screens.separateAudioLabel
import com.xanyme.app.ui.screens.separateAudioPickIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Proof12235ContractTest {
    @Test fun separateAudioAlwaysPicked() {
        assertEquals(0, separateAudioPickIndex(listOf("Japanese", "English"), emptyList(), "original"))
        assertEquals(1, separateAudioPickIndex(listOf("Japanese", "English"), emptyList(), "dub"))
        assertEquals(0, separateAudioPickIndex(listOf("128 kbps"), emptyList(), "soft"))
        assertEquals(-1, separateAudioPickIndex(emptyList(), emptyList(), "dub"))
    }
    @Test fun preferredLanguageWins() {
        assertEquals(2, separateAudioPickIndex(listOf("Japanese", "English", "Hindi"), listOf("Hindi"), "original"))
    }
    @Test fun honestLabels() {
        assertTrue(separateAudioLabel("Japanese").contains("Original"))
        assertTrue(separateAudioLabel("English").contains("Dub"))
    }
}
