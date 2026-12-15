package com.xanyme.app.ui.theme

import android.content.Context
import android.preference.PreferenceManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Appearance options (1.22.6, from RESEARCH-CUSTOMIZATION.md):
 * AMOLED black + card score visibility. Snapshot state like
 * AccentStore, so a Settings pick applies live both faces.
 * Defaults = the shipped look (AMOLED off, score shown).
 */
object AppearanceStore {
    const val KEY_AMOLED = "appearance_amoled"
    const val KEY_CARD_SCORE = "appearance_card_score"

    var amoled by mutableStateOf(false)
        private set
    var cardScore by mutableStateOf(true)
        private set

    fun init(context: Context) {
        @Suppress("DEPRECATION")
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        amoled = prefs.getBoolean(KEY_AMOLED, false)
        cardScore = prefs.getBoolean(KEY_CARD_SCORE, true)
    }

    fun setAmoled(context: Context, value: Boolean) {
        amoled = value
        @Suppress("DEPRECATION")
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit().putBoolean(KEY_AMOLED, value).apply()
    }

    fun setCardScore(context: Context, value: Boolean) {
        cardScore = value
        @Suppress("DEPRECATION")
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit().putBoolean(KEY_CARD_SCORE, value).apply()
    }
}
