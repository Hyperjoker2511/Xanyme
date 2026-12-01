package eu.kanade.tachiyomi.animesource

import androidx.preference.PreferenceScreen

/**
 * Host-side declaration of the extension API's configurable-source
 * contract. Many extensions' source classes implement this interface
 * (it is how they expose their settings). Without this exact class on
 * the host side, the runtime cannot even LOAD those source classes —
 * their interface resolution fails — so the loader finds nothing.
 */
interface ConfigurableAnimeSource : AnimeCatalogueSource {
    fun setupPreferenceScreen(screen: PreferenceScreen)
}
