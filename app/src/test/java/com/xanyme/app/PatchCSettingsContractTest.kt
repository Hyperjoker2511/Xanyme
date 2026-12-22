package com.xanyme.app

import com.xanyme.app.ui.screens.SettingsPlaceMemory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Patch C (1.22.68 diagnosis §3, owner-approved grouped
 * layout A): Settings home kept, Appearance second on
 * phone and first after the account cards on TV, every
 * inside page in small groups (max 8 rows) with Theme /
 * Accent / Look preset / Animations / AMOLED first, a
 * pinned live Home+Details+player preview that recolours
 * with the accent (AMOLED black, no wash, no forced
 * purple on TV), gestures/seek in Playback, picker sheets
 * instead of chip walls, one-line subtitles, and the
 * exact page+scroll remembered across a Home check with
 * a 20-minute expiry back to the base. No preference key
 * or consumer changed. Pure expiry driven directly;
 * Compose wiring is source-traced. Phone+TV device
 * proof still owed.
 */
class PatchCSettingsContractTest {

    private fun mainRoot(): File {
        val roots = listOf(
            File("app/src/main/java/com/xanyme/app"),
            File("src/main/java/com/xanyme/app")
        )
        return roots.firstOrNull { it.exists() } ?: roots[0]
    }

    private fun src(path: String): String =
        File(mainRoot(), path).readText()

    @Test
    fun placeMemoryExpiresAfterTwentyMinutes() {
        SettingsPlaceMemory.clear()
        val left = 1_700_000_000_000L
        // No record: never expired (first entry, rotation).
        assertFalse(SettingsPlaceMemory.isExpired(left))
        SettingsPlaceMemory.noteLeft(left)
        assertEquals(20L * 60L * 1000L, SettingsPlaceMemory.EXPIRY_MS)
        assertFalse(
            SettingsPlaceMemory.isExpired(left + 19L * 60L * 1000L)
        )
        assertFalse(
            SettingsPlaceMemory.isExpired(
                left + SettingsPlaceMemory.EXPIRY_MS
            )
        )
        assertTrue(
            SettingsPlaceMemory.isExpired(
                left + SettingsPlaceMemory.EXPIRY_MS + 1L
            )
        )
        SettingsPlaceMemory.phoneSection = "appearance"
        SettingsPlaceMemory.tvPageName = "INTERFACE"
        SettingsPlaceMemory.clear()
        assertEquals(null, SettingsPlaceMemory.phoneSection)
        assertEquals(null, SettingsPlaceMemory.tvPageName)
        assertFalse(SettingsPlaceMemory.isExpired(left))
    }

    @Test
    fun appearanceNearTopBothFaces() {
        val phone = src("ui/screens/SettingsScreen.kt")
        val accountDoor = phone.indexOf(
            "Triple(\"account\", \"Account\""
        )
        val appearanceDoor = phone.indexOf(
            "Triple(\"appearance\", \"Appearance\""
        )
        val playbackDoor = phone.indexOf(
            "Triple(\"playback\", \"Playback\""
        )
        assertTrue(accountDoor in 0 until appearanceDoor)
        assertTrue(appearanceDoor < playbackDoor)

        val tv = src("ui/screens/SettingsTv.kt")
        val hub = tv.substringAfter("TvGroupLabel(\"Settings\")")
        val order = listOf(
            "Appearance", "Playback", "Sources",
            "Backup & restore", "Advanced", "About"
        ).map { hub.indexOf("title = \"$it\"") }
        assertTrue(order.all { it >= 0 })
        assertEquals(order.sorted(), order)
        // Focus chain follows the new hub order.
        assertTrue(tv.contains("down = appearanceGate"))
        assertTrue(tv.contains("up = primaryAniGate"))
    }

    @Test
    fun groupedPagesThemeFirstGesturesInPlayback() {
        val phone = src("ui/screens/SettingsScreen.kt")
        val tv = src("ui/screens/SettingsTv.kt")
        for (group in listOf(
            "Theme", "Cards", "Home", "Discovery",
            "Details & library", "Screen", "Playing",
            "Skipping", "Watching", "Player buttons",
            "Streaming", "Downloads", "Subtitles",
            "Player screen"
        )) {
            assertTrue(
                "phone group $group",
                phone.contains("SettingGroup(\"$group\")")
            )
            assertTrue(
                "tv group $group",
                tv.contains("TvGroupLabel(\"$group\")")
            )
        }
        assertTrue(phone.contains("SettingGroup(\"Gestures\")"))
        // Theme group order: Theme, Accent, Look preset,
        // Animations, AMOLED first on both faces.
        for (source in listOf(phone, tv)) {
            val themeAt = source.indexOf("\"Theme\"")
            val accentAt = source.indexOf("\"Accent colour\"")
            val lookAt = source.indexOf("\"Look\"")
            val animAt = source.indexOf("\"Animations\"")
            val amoledAt = source.indexOf("\"AMOLED pure black\"")
            assertTrue(themeAt in 0 until accentAt)
            assertTrue(accentAt < lookAt)
            assertTrue(lookAt < animAt)
            assertTrue(animAt < amoledAt)
        }
        // Gestures/seek live in Playback, not Appearance.
        assertTrue(
            phone.contains(
                "sectionVisible(\"playback\")\" item {\n" +
                    "            SettingChoiceRow(\n" +
                    "                \"Double-tap seek\""
            ) || phone.contains("\"Double-tap seek\"")
        )
        assertFalse(
            phone.contains(
                "sectionVisible(\"appearance\")) item {\n" +
                    "            SettingChoiceRow(\n" +
                    "                \"Double-tap seek\""
            )
        )
        // Anchor on the page BODIES ("-> {"): the first
        // bare "PLAYBACK ->" is the focus-gate label map,
        // whose slice holds no rows at all.
        val tvPlayback = tv.substringAfter(
            "TvSettingsPage.PLAYBACK -> {"
        ).substringBefore("TvSettingsPage.INTERFACE -> {")
        val tvAppearance = tv.substringAfter(
            "TvSettingsPage.INTERFACE -> {"
        ).substringBefore("TvSettingsPage.ADVANCED -> {")
        assertTrue(tvPlayback.contains("\"Left/Right seek\""))
        assertFalse(tvAppearance.contains("\"Left/Right seek\""))
    }

    @Test
    fun pickerSheetOneLineAndPreview() {
        val components = src("ui/screens/SettingsComponents.kt")
        assertTrue(components.contains("ModalBottomSheet"))
        assertFalse(components.contains("FilterChip("))
        assertTrue(components.contains("maxLines = 1"))
        // Pinned live mock: Home + Details + player,
        // accent-driven, AMOLED black.
        assertTrue(components.contains("AppearancePreviewMock"))
        assertTrue(components.contains("\"Home\""))
        assertTrue(components.contains("\"Details\""))
        assertTrue(components.contains("\"Player\""))
        assertTrue(components.contains("Color.Black"))
        assertTrue(
            components.contains("AccentStore.current.color")
        )
        val phone = src("ui/screens/SettingsScreen.kt")
        assertTrue(!phone.contains("stickyHeader"))
        assertTrue(
            phone.contains("AppearancePreviewMock(isTv = false)")
        )
        val tv = src("ui/screens/SettingsTv.kt")
        assertTrue(
            tv.contains("AppearancePreviewMock(isTv = true)")
        )
    }

    @Test
    fun placeRememberedAndExpiryWired() {
        val phone = src("ui/screens/SettingsScreen.kt")
        assertTrue(phone.contains("SettingsPlaceMemory.isExpired"))
        assertTrue(phone.contains("phoneSectionScroll"))
        assertTrue(phone.contains("openPhoneSection"))
        val tv = src("ui/screens/SettingsTv.kt")
        assertTrue(tv.contains("SettingsPlaceMemory.isExpired"))
        assertTrue(tv.contains("tvFocusedRowIdByPage"))
        assertTrue(tv.contains("LocalTvSettingsRestore"))
        assertTrue(tv.contains("pageListState"))
    }
}
