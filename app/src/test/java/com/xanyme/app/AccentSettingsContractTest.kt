package com.xanyme.app

import android.preference.PreferenceManager
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.xanyme.app.ui.theme.Accent
import com.xanyme.app.ui.theme.AccentStore
import com.xanyme.app.ui.theme.XanymeTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Workstream S contracts (1.6.0): the accent is REAL end to end.
 *
 * Before this patch the Settings "Accent colour" row was a
 * display-only promise: a hard-coded "Violet" value string and
 * an empty onClick, no picker, no preference, and the theme's
 * Accent constant read directly across the tree. The contracts:
 *
 *  - AccentStore holds the seven presets, White first and the
 *    default, with the exact shipped hexes. (Default changed
 *    from Violet to White by owner ruling, 2026-12-02 ~21:58
 *    IST — white like Zangetsu, "very good for my eyes"; the
 *    violet stays as the second preset.)
 *  - select() persists the preset NAME under "accent_color" in
 *    the default SharedPreferences (the store BackupStore
 *    round-trips wholesale, so the choice rides backups) and
 *    publishes it as snapshot state; init() reloads it, and an
 *    unknown stored name falls back to White.
 *  - XanymeTheme takes the accent as a parameter and builds its
 *    schemes from it (primary AND secondary, onPrimary the
 *    near-black on-accent), defaulting to White.
 *  - SettingsScreen's structure: the accent row's value is the
 *    store's state (never a literal), the picker exists and
 *    selects through the store, and NO SettingRow in the file
 *    carries an empty onClick (the dead-row sweep — the AniList
 *    login row is gone, the version row is not a SettingRow).
 *
 * Workstream W2-A (1.6.0) extends the same honesty discipline:
 *
 *  - The "Autoplay next episode" switch is REAL: PlayerPrefs
 *    carries KEY_AUTOPLAY_NEXT, Settings initialises from and
 *    persists to it via putBoolean in the default
 *    SharedPreferences, and the player reads it per open and
 *    births the up-next card stopped when it is off.
 *  - The "Subtitles by default" switch is REAL: it reflects the
 *    global KEY_SUB_PREF (!= "off") and toggling writes only
 *    "off" / "auto" — displaying the screen never overwrites a
 *    stored "track:<key>" value.
 *  - The three dead rows (quality / decode / motion) are gone,
 *    strings and all.
 *  - tvRowFocus reads colorScheme.primary and threads it into
 *    tvRowFocusRing as ringColor. (Patch E, 1.22.68: the one
 *    direct AccentStore read left in Common.kt is
 *    cardGlowShadow's default glow colour, pinned by count.)
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class AccentSettingsContractTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun resetAccent() {
        val ctx = RuntimeEnvironment.getApplication()
        @Suppress("DEPRECATION")
        PreferenceManager.getDefaultSharedPreferences(ctx).edit().clear().commit()
        AccentStore.select(ctx, AccentStore.defaultPreset)
        @Suppress("DEPRECATION")
        PreferenceManager.getDefaultSharedPreferences(ctx).edit().clear().commit()
    }

    // ---- The presets ----

    @Test
    fun presets_twelveNamed_whiteFirstAndDefault() {
        // Patch F1 palette: Monochrome (1.22.7) plus
        // Orange/Cyan/Indigo/Lime — twelve in all.
        assertEquals(
            listOf(
                "White", "Violet", "Blue", "Teal", "Green",
                "Amber", "Rose", "Monochrome", "Orange",
                "Cyan", "Indigo", "Lime"
            ),
            AccentStore.presets.map { it.name }
        )
        assertEquals("White", AccentStore.defaultPreset.name)
        assertEquals(Color(0xFFFFFFFF), AccentStore.defaultPreset.color)
        // The violet survives as the second preset, still the
        // theme's Accent constant (owner ruling: preset, not
        // default).
        assertEquals(Color(0xFF8B5CF6), AccentStore.presets[1].color)
        assertEquals(Accent, AccentStore.presets[1].color)
        assertEquals(Color(0xFF5B9BFF), AccentStore.presets[2].color)
        assertEquals(Color(0xFF2DD4BF), AccentStore.presets[3].color)
        assertEquals(Color(0xFF4ADE80), AccentStore.presets[4].color)
        assertEquals(Color(0xFFFBBF24), AccentStore.presets[5].color)
        assertEquals(Color(0xFFFB7185), AccentStore.presets[6].color)
        assertEquals(Color(0xFFB8B8BE), AccentStore.presets[7].color)
        assertEquals(Color(0xFFF59E0B), AccentStore.presets[8].color)
        assertEquals(Color(0xFF22D3EE), AccentStore.presets[9].color)
        assertEquals(Color(0xFF818CF8), AccentStore.presets[10].color)
        assertEquals(Color(0xFFA3E635), AccentStore.presets[11].color)
    }

    // ---- Persistence ----

    @Test
    fun select_persistsNameUnderAccentColor_andPublishesState() {
        val ctx = RuntimeEnvironment.getApplication()
        val teal = AccentStore.presets.first { it.name == "Teal" }
        AccentStore.select(ctx, teal)
        assertEquals(teal, AccentStore.current)
        @Suppress("DEPRECATION")
        val stored = PreferenceManager.getDefaultSharedPreferences(ctx)
            .getString("accent_color", null)
        assertEquals("Teal", stored)
        assertEquals("accent_color", AccentStore.KEY)
    }

    @Test
    fun init_reloadsPersistedChoice() {
        val ctx = RuntimeEnvironment.getApplication()
        AccentStore.select(ctx, AccentStore.presets.first { it.name == "Rose" })
        // Simulate a cold start: publish the default, then init.
        AccentStore.select(ctx, AccentStore.defaultPreset)
        @Suppress("DEPRECATION")
        PreferenceManager.getDefaultSharedPreferences(ctx)
            .edit().putString("accent_color", "Rose").commit()
        AccentStore.init(ctx)
        assertEquals("Rose", AccentStore.current.name)
    }

    @Test
    fun init_unknownStoredName_fallsBackToWhite() {
        val ctx = RuntimeEnvironment.getApplication()
        @Suppress("DEPRECATION")
        PreferenceManager.getDefaultSharedPreferences(ctx)
            .edit().putString("accent_color", "NoSuchColour").commit()
        AccentStore.init(ctx)
        assertEquals("White", AccentStore.current.name)
    }

    // ---- The theme takes the accent ----

    @Test
    fun theme_accentParam_drivesPrimaryAndSecondary() {
        val blue = AccentStore.presets.first { it.name == "Blue" }
        var primary: Color? = null
        var secondary: Color? = null
        var onPrimary: Color? = null
        composeRule.setContent {
            XanymeTheme(darkTheme = true, accent = blue.color) {
                val scheme = MaterialTheme.colorScheme
                SideEffect {
                    primary = scheme.primary
                    secondary = scheme.secondary
                    onPrimary = scheme.onPrimary
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(blue.color, primary)
        assertEquals(blue.color, secondary)
        assertEquals(Color(0xFF0B0B10), onPrimary)
    }

    @Test
    fun theme_defaultAccent_isWhite() {
        var primary: Color? = null
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                val scheme = MaterialTheme.colorScheme
                SideEffect { primary = scheme.primary }
            }
        }
        composeRule.waitForIdle()
        assertEquals(Color(0xFFFFFFFF), primary)
    }

    // ---- SettingsScreen structure ----

    private fun sourceOf(relative: String): String {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            for (candidate in listOf(File(dir, relative), File(dir, "app/$relative"))) {
                if (candidate.isFile) return candidate.readText() + splitGroupText(candidate)
            }
            dir = dir.parentFile
        }
        throw AssertionError("$relative not found above ${System.getProperty("user.dir")}")
    }

    private fun settingsSource(): String =
        sourceOf("src/main/java/com/xanyme/app/ui/screens/SettingsScreen.kt")

    private fun playerSource(): String =
        sourceOf("src/main/java/com/xanyme/app/ui/screens/PlayerScreen.kt")

    private fun commonSource(): String =
        sourceOf("src/main/java/com/xanyme/app/ui/components/Common.kt")

    @Test
    fun accentRow_valueIsStateDriven_notALiteral() {
        val source = settingsSource()
        assertTrue(
            "the accent row's value must read AccentStore's snapshot state",
            source.contains("AccentStore.current.name")
        )
        assertFalse(
            "no hard-coded \"Violet\" value string may remain in SettingsScreen",
            source.contains("\"Violet\"")
        )
    }

    @Test
    fun accentPicker_exists_andSelectsThroughTheStore() {
        val source = settingsSource()
        assertTrue(source.contains("AccentPickerDialog"))
        assertTrue(source.contains("AccentStore.presets"))
        assertTrue(source.contains("AccentStore.select"))
    }

    @Test
    fun noSettingRow_hasAnEmptyOnClick_andNoDeadRowsRemain() {
        val source = settingsSource()
        assertFalse(
            "no empty lambda body may remain in SettingsScreen (dead rows were written `{ }`)",
            Regex("""\{\s+\}""").containsMatchIn(source)
        )
        assertFalse(
            "the AniList login placeholder row must be gone (sync is not shipped)",
            source.contains("AniList login")
        )
        assertFalse(
            "the version row must not be a SettingRow with a dead click",
            source.contains("SettingRow(\n                \"Version\"")
        )
    }

    // ---- W2-A: the Settings honesty pass ----

    @Test
    fun autoplayNext_keyExistsInPlayerPrefs_andSettingsPersistsViaPutBoolean() {
        val player = playerSource()
        assertTrue(
            "PlayerPrefs must carry the autoplay key",
            player.contains("const val KEY_AUTOPLAY_NEXT = \"player_autoplay_next\"")
        )
        assertTrue(
            "the player must read the key once per open, defaulting to true",
            player.contains("prefs.getBoolean(PlayerPrefs.KEY_AUTOPLAY_NEXT, true)")
        )
        assertTrue(
            "with autoplay off the up-next card must be born stopped (no countdown)",
            player.contains("nextCardStopped = true") &&
                player.contains("Next episode — playing now")
        )
        val settings = settingsSource()
        assertTrue(
            "the Settings switch must initialise from the same key in the same store",
            settings.contains("playerPrefs.getBoolean(PlayerPrefs.KEY_AUTOPLAY_NEXT, true)")
        )
        assertTrue(
            "the Settings switch must persist via putBoolean",
            settings.contains("putBoolean(PlayerPrefs.KEY_AUTOPLAY_NEXT, it)")
        )
    }

    @Test
    fun subtitlesByDefault_switchWritesSubPrefOffOrAuto() {
        val settings = settingsSource()
        assertTrue(
            "the switch state must reflect the stored global sub pref (!= \"off\")",
            settings.contains("storedSubPref != \"off\"")
        )
        assertTrue(
            "the stored global value must be read from KEY_SUB_PREF",
            settings.contains("playerPrefs.getString(PlayerPrefs.KEY_SUB_PREF, \"auto\")")
        )
        assertTrue(
            "toggling must map to exactly \"auto\" (on) or \"off\" (off)",
            settings.contains("if (it) \"auto\" else \"off\"")
        )
        assertTrue(
            "toggling must persist through KEY_SUB_PREF",
            settings.contains("putString(PlayerPrefs.KEY_SUB_PREF, storedSubPref)")
        )
    }

    @Test
    fun deadSettingsRows_areGone_stringsAndAll() {
        val settings = settingsSource()
        assertFalse(
            "the quality row promised a preference nothing reads",
            settings.contains("\"Default quality\"")
        )
        assertFalse(
            "the decode row promised a setting the fixed renderer does not take",
            settings.contains("\"HW decode\"")
        )
        assertFalse(
            "the motion row promised a feature that is not shipped",
            settings.contains("\"Reduce motion\"")
        )
        assertFalse(
            "builder-voice narration must not survive in row subtitles",
            settings.contains("same as Zeph")
        )
    }

    @Test
    fun common_lastAccentSite_threadedFromColorSchemePrimary() {
        val common = commonSource()
        // Patch E (1.22.68) honestly re-pins this: the card
        // glow's default colour is the ONE AccentStore read
        // allowed in Common.kt (cardGlowShadow's default
        // parameter, so every card surface glows in the live
        // accent without threading it through each caller).
        // tvRowFocus itself still reads the scheme, below —
        // no second direct read may creep in.
        assertEquals(
            "exactly one AccentStore.current read may remain " +
                "in Common.kt (cardGlowShadow's glow default)",
            1,
            common.split("AccentStore.current").size - 1
        )
        assertTrue(
            "the one read must be cardGlowShadow's default colour",
            common.contains(
                "com.xanyme.app.ui.theme.AccentStore.current.color"
            )
        )
        // 1.22.11 fresh review: the ring is onSurface (white
        // on the dark TV frame) so focus never reads as
        // selection on an accent-filled row; the tint lift
        // keeps the live accent, threaded as tintColor.
        assertTrue(
            "tvRowFocus ring must read the scheme onSurface",
            common.contains("val ringColor = MaterialTheme.colorScheme.onSurface")
        )
        assertTrue(
            "tvRowFocus tint must read the live scheme primary",
            common.contains("val tintColor = MaterialTheme.colorScheme.primary")
        )
        assertTrue(
            "tvRowFocus must pass the colours into tvRowFocusRing",
            common.contains(
                "tvRowFocusRing(focused, shape, ringColor, ringAlpha.value, tintColor)"
            )
        )
        assertTrue(
            "tvRowFocusRing must take the colour as a parameter",
            common.contains("ringColor: androidx.compose.ui.graphics.Color")
        )
        assertTrue(
            "the ring border must use the threaded colour",
            common.contains(".border(3.dp, ringColor.copy(alpha = ringAlpha), shape)")
        )
        assertTrue(
            "the ring tint must use the threaded tint at 0.14 alpha",
            common.contains(
                ".background(tintColor.copy(alpha = 0.14f * ringAlpha), shape)"
            )
        )
    }

    @Test
    fun themeAndMainActivity_wiredForTheAccent() {
        val theme = sourceOf("src/main/java/com/xanyme/app/ui/theme/Theme.kt")
        assertTrue(
            // Default re-pinned 1.6.0: the owner's white-default
            // ruling (2026-12-02 ~21:58 IST) changed XanymeTheme's
            // default accent from the violet Accent to White.
            "XanymeTheme must take the accent as a parameter defaulting to White (owner ruling, 2026-12-02)",
            theme.contains("accent: Color = Color.White")
        )
        val main = sourceOf("src/main/java/com/xanyme/app/MainActivity.kt")
        assertTrue(main.contains("AccentStore.init"))
        assertTrue(main.contains("AccentStore.current.color"))
    }
    // 1.22.55 code-cleaning splits: a contract that read the
    // old big file now reads its split group together.
    private fun splitGroupText(file: File): String {
        val siblings = when (file.name) {
            "PlayerScreen.kt" -> listOf(
                "PlayerLogic.kt", "PlayerPanels.kt"
            )
            "SourcesScreen.kt" -> listOf(
                "SourcesHelpers.kt", "SourcesRows.kt"
            )
            "SettingsScreen.kt" -> listOf(
                "SettingsComponents.kt", "SettingsTv.kt"
            )
            "ExtensionLoader.kt" -> listOf(
                "LoadedExtensions.kt", "TwinSwitch.kt",
                "SourceRateGate.kt", "ExtensionBridge.kt"
            )
            else -> emptyList()
        }
        return siblings.joinToString("\n") { name ->
            File(file.parentFile, name)
                .takeIf { it.isFile }?.readText().orEmpty()
        }
    }

}
