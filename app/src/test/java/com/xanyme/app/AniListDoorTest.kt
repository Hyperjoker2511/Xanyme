package com.xanyme.app

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.xanyme.app.data.AniListAuth
import com.xanyme.app.data.SoftwareAniListKeyProvider
import com.xanyme.app.ui.screens.AniListDoor
import com.xanyme.app.ui.theme.XanymeTheme
import java.util.Base64
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Package B contracts (1.10.0): the Settings AniList door in
 * its three states (spec 190 §4). The door reads [AniListAuth]
 * directly, so each test seeds the REAL dedicated store under
 * Robolectric (software key provider injected, as in
 * AniListAuthTest) and composes the production door.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w960dp-h540dp-xhdpi")
class AniListDoorTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context

    private fun fixtureJwt(expSeconds: Long): String {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        fun seg(json: String): String =
            encoder.encodeToString(json.toByteArray(Charsets.UTF_8))
        val header = seg("{\"alg\":\"HS256\",\"typ\":\"JWT\"}")
        val payload = seg(
            "{\"sub\":\"777\",\"exp\":$expSeconds,\"iat\":1700000000," +
                "\"iss\":\"https://anilist.co\",\"aud\":\"58835\",\"name\":\"DoorUser\"}"
        )
        val signature = encoder.encodeToString(ByteArray(48) { (it * 5 + 1).toByte() })
        return "$header.$payload.$signature"
    }

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        AniListAuth.keyProvider = SoftwareAniListKeyProvider()
        AniListAuth.signOut(context)
    }

    private fun setDoor() {
        composeRule.setContent {
            XanymeTheme(darkTheme = true) {
                AniListDoor(
                    isTv = true,
                    onOpenSignIn = { /* the panel itself is not under test here */ },
                    onAuthChanged = { /* re-reads are driven by the store in production */ }
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun signedOut_showsTheSignInRow() {
        setDoor()
        composeRule.onNodeWithText("AniList").assertIsDisplayed()
        composeRule.onNodeWithText("Sync your library with your AniList list")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Sign in").assertIsDisplayed()
    }

    @Test
    fun signedIn_showsTheUsernameAndSync() {
        AniListAuth.saveSession(context, fixtureJwt(2_000_000_000L), 777, "DoorUser")
        setDoor()
        composeRule.onNodeWithText("AniList account").assertIsDisplayed()
        composeRule.onNodeWithText("DoorUser").assertIsDisplayed()
        composeRule.onNodeWithText("Sync now").assertIsDisplayed()
        composeRule.onNodeWithText("Not synced yet").assertIsDisplayed()
        composeRule.onNodeWithText("Sync").assertIsDisplayed()
        // "Sign out" is both the row's label and its value; the
        // row merges them into ONE semantics node (its text reads
        // [Sign out, Stop syncing with AniList - ...]).
        composeRule.onAllNodesWithText("Sign out").assertCountEquals(1)
    }

    @Test
    fun expired_showsSignInExpiredAndSignInAgain() {
        AniListAuth.saveSession(context, fixtureJwt(1_000_000_000L), 777, "DoorUser")
        setDoor()
        composeRule.onNodeWithText("Sign-in expired").assertIsDisplayed()
        composeRule.onNodeWithText("Sign in again").assertIsDisplayed()
        // Sync now is replaced in the expired state, and Sign
        // out remains available.
        composeRule.onNodeWithText("Sync now").assertDoesNotExist()
        // "Sign out" is both the row's label and its value; the
        // row merges them into ONE semantics node (its text reads
        // [Sign out, Stop syncing with AniList - ...]).
        composeRule.onAllNodesWithText("Sign out").assertCountEquals(1)
    }
}
