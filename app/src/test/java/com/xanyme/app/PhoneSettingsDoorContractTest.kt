package com.xanyme.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.xanyme.app.data.AniListAuth
import com.xanyme.app.data.SoftwareAniListKeyProvider
import com.xanyme.app.ui.screens.SettingsScreen
import com.xanyme.app.ui.theme.XanymeTheme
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
 * The phone Settings door (1.11.0): before this build the
 * phone had NO way to open Settings — the settings destination
 * existed, but only the TV TopBar navigated to it (the phone
 * bottom bar's five items are home / browse / search / library
 * / sources). The fix is a phone-only top bar overlay in
 * MainActivity carrying a Settings gear, shown on the tab
 * routes and never over the player or a details screen.
 *
 * The contracts:
 *
 *  - The pure visibility rule (MainActivity's phoneBarVisible /
 *    PHONE_BAR_ROUTES): true on exactly the tab routes — home /
 *    browse / search / library / sources and installed (the
 *    phone Sources tab's route) — with no player and no details
 *    up; false on every other route base — settings itself,
 *    diagnostics, schedule and the rest — and false whenever
 *    the player or a details screen is up, on any route.
 *  - Reachability: the destination the gear navigates to is
 *    real and complete on the phone — the production
 *    SettingsScreen composed with isTv = false carries the
 *    AniList door entry, the accent entry, the backup and
 *    restore entries and the Diagnostics entry, under their
 *    shipped labels.
 *
 * TV is untouched by the feature (every MainActivity addition
 * is gated on !isTv), so no TV composition is pinned here.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w411dp-h891dp-xhdpi")
class PhoneSettingsDoorContractTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun setUp() {
        // The AniList door inside SettingsScreen reads the REAL
        // AniListAuth store; seed it signed-out exactly as
        // AniListDoorTest does, so the door renders its
        // signed-out entry.
        val context = RuntimeEnvironment.getApplication()
        AniListAuth.keyProvider = SoftwareAniListKeyProvider()
        AniListAuth.signOut(context)
    }

    // ---- The nav model (pure) ----

    @Test
    fun phoneBarRoutes_areExactlyTheTabRoutes() {
        // The five bottom-nav tabs; the Sources tab's route base
        // is "installed", and "sources" is kept beside it.
        assertEquals(
            setOf("home", "browse", "search", "library", "sources", "installed", "history", "downloads"),
            PHONE_BAR_ROUTES
        )
    }

    @Test
    fun phoneBarVisible_trueOnEveryTabRoute() {
        for (route in listOf("home", "browse", "search", "library", "sources", "installed", "history", "downloads")) {
            assertTrue(
                "the phone bar must show on $route",
                phoneBarVisible(route, isPlayer = false, isDetails = false)
            )
        }
    }

    @Test
    fun phoneBarVisible_falseOnNonTabRoutes() {
        for (route in listOf(
            "settings", "diagnostics", "schedule",
            "source", "details", "sdetails", "player", "playerx"
        )) {
            assertFalse(
                "the phone bar must not show on $route",
                phoneBarVisible(route, isPlayer = false, isDetails = false)
            )
        }
    }

    @Test
    fun phoneBarVisible_falseWheneverPlayerOrDetails() {
        for (route in PHONE_BAR_ROUTES) {
            assertFalse(
                "the phone bar must not cover the player (route $route)",
                phoneBarVisible(route, isPlayer = true, isDetails = false)
            )
            assertFalse(
                "the phone bar must not cover a details screen (route $route)",
                phoneBarVisible(route, isPlayer = false, isDetails = true)
            )
            assertFalse(
                "the phone bar must not show with player and details up (route $route)",
                phoneBarVisible(route, isPlayer = true, isDetails = true)
            )
        }
    }

    // ---- Reachability: the phone Settings composition ----

    @Test
    fun phoneSettings_carriesTheAniListAccentBackupAndDiagnosticsEntries() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                SettingsScreen(isTv = false)
            }
        }
        composeRule.waitForIdle()
        val list = composeRule.onNode(hasScrollAction())

        // Phone Settings is section doors (1.22.6);
        // Patch C moved Appearance second, right after
        // Account, and it carries the accent entry.
        list.performScrollToNode(hasText("Appearance"))
        composeRule.onNodeWithText("Appearance").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollAction())
            .performScrollToNode(hasText("Accent colour"))
        composeRule.onNodeWithText("Accent colour").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Buttons, focus rings and progress"
        ).assertIsDisplayed()
        composeRule.onNode(hasScrollAction())
            .performScrollToNode(hasText("‹ All settings"))
        composeRule.onNodeWithText("‹ All settings").performClick()
        composeRule.waitForIdle()

        // About carries Report a problem + backup/restore.
        composeRule.onNode(hasScrollAction())
            .performScrollToNode(hasText("About"))
        composeRule.onNodeWithText("About").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollAction())
            .performScrollToNode(hasText("Report a problem"))
        composeRule.onNodeWithText("Report a problem").assertIsDisplayed()
        composeRule.onNode(hasScrollAction())
            .performScrollToNode(hasText("Back up my data"))
        composeRule.onNodeWithText("Back up my data").assertIsDisplayed()
        composeRule.onNode(hasScrollAction())
            .performScrollToNode(hasText("Restore from backup"))
        composeRule.onNodeWithText("Restore from backup").assertIsDisplayed()
        composeRule.onNode(hasScrollAction())
            .performScrollToNode(hasText("‹ All settings"))
        composeRule.onNodeWithText("‹ All settings").performClick()
        composeRule.waitForIdle()

        // Account carries the AniList door (signed out).
        composeRule.onNode(hasScrollAction())
            .performScrollToNode(hasText("Account"))
        composeRule.onNodeWithText("Account").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollAction())
            .performScrollToNode(hasText("AniList"))
        // AniList appears on the door and the primary
        // tracker choice; the door's own line is unique.
        assertTrue(
            composeRule.onAllNodesWithText("AniList")
                .fetchSemanticsNodes().isNotEmpty()
        )
        composeRule.onNodeWithText("Sync your library with your AniList list")
            .assertIsDisplayed()
        // AniList + MAL doors both offer Sign in.
        assertTrue(
            composeRule.onAllNodesWithText("Sign in")
                .fetchSemanticsNodes().isNotEmpty()
        )
    }
}
