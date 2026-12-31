package com.robert4lyf.hypershop.ui.settings

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.testutil.Shots
import com.robert4lyf.hypershop.ui.theme.HyperShopTheme
import com.robert4lyf.hypershop.watch.WatchLinkState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val UI =
    SettingsUi(
        loaded = true,
        staples = listOf("olive oil", "pepper", "salt", "water"),
        aisles = AisleCode.entries.take(4),
        watchStatus = "Watch not connected",
        watchCanRetry = true,
        spentThisMonthUsd = 0.04,
        callsToday = 3,
    )

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class SettingsScreenTest {
    @get:Rule val compose = createComposeRule()

    private val events = mutableListOf<String>()
    private val actions =
        SettingsActions(
            onRemoveStaple = { events += "staple $it" },
            onRanOut = { events += "ran out $it" },
            onMoveAisle = { a, d -> events += "aisle $a $d" },
            onMoveAisleTo = { a, i -> events += "aisle $a to $i" },
            onResetAisles = { events += "reset aisles" },
            onWatchRetry = { events += "watch retry" },
            onSaveKey = { events += "key ${it.length}" },
            onRemoveKey = { events += "remove key" },
            onDebugLog = { events += "log $it" },
        )

    private fun show(
        ui: SettingsUi = UI,
        dark: Boolean = false,
    ) = compose.setContent { HyperShopTheme(dark = dark, dynamicColor = false) { SettingsScreen(ui, actions) } }

    @Test
    fun groupsKeyFieldAndControls() {
        show()
        // Step AC: a staple is one chip, no icons inside; a tap opens "Add to list once" and "Remove".
        compose.onNodeWithTag("staple-salt").performScrollTo().performClick()
        compose.onNodeWithTag("remove-staple-salt").performClick()
        compose.onNodeWithTag("staple-salt").performClick()
        compose.onNodeWithTag("ran-out-salt").performClick()
        compose.onNodeWithContentDescription("Remove salt").assertDoesNotExist()
        val list = compose.onNodeWithTag("settings")
        list.performScrollToNode(hasTestTag("watch-retry"))
        compose.onNodeWithTag("watch-retry").performClick()
        list.performScrollToNode(hasTestTag("key-field"))
        val field = compose.onNodeWithTag("key-field")
        assertTrue(field.fetchSemanticsNode().config.contains(SemanticsProperties.Password))
        field.performTextInput("abcdef")
        list.performScrollToNode(hasText("Save and test"))
        compose.onNodeWithText("Save and test").performClick()
        list.performScrollToNode(hasTestTag("spend"))
        compose.onNodeWithText("Spent this month: $0.04 of $2.00 · 3 of 50 calls today").assertExists()
        list.performScrollToNode(hasText("Show the debug log"))
        compose.onNodeWithText("Show the debug log").assertIsOff().performClick()
        assertEquals(listOf("staple salt", "ran out salt", "watch retry", "key 6", "log true"), events)
    }

    @Test
    fun savedKeyShowsTestAndRemove() {
        show(UI.copy(hasKey = true, keyStatus = KeyStatus.BAD_KEY))
        compose.onNodeWithTag("settings").performScrollToNode(hasTestTag("key-status"))
        compose.onNodeWithText("✗ Anthropic didn't accept that key").assertExists()
        // Removing asks first.
        compose.onNodeWithText("Remove key").performClick()
        compose.onNodeWithText("Keep").performClick()
        compose.onNodeWithText("Remove key").performClick()
        compose.onNodeWithText("Remove").performClick()
        assertEquals(listOf("remove key"), events)
    }

    @Test
    fun aMalformedKeyIsToldApartFromARejectedOne() {
        show(UI.copy(keyStatus = KeyStatus.MALFORMED))
        compose.onNodeWithTag("settings").performScrollToNode(hasTestTag("key-status"))
        compose.onNodeWithText("✗ That isn't a key").assertExists()
        compose.onNodeWithContentDescription("Paste").assertExists()
    }

    @Test
    fun aislesMoveToTheEndsAndResetAfterAsking() {
        // The walking order is its own screen (UX review 22). Step AD.1: rows move by their handles, or TalkBack's
        // Move up / to top / to bottom.
        compose.setContent { HyperShopTheme(dynamicColor = false) { AislesScreen(UI, actions) } }
        val second = UI.aisles[1]

        fun move(label: String) {
            val all = compose.onNodeWithTag("aisle-row-${second.name}").fetchSemanticsNode().config[SemanticsActions.CustomActions]
            compose.runOnIdle { all.single { it.label == label }.action() }
        }
        move("Move ${second.displayName} up")
        move("Move ${second.displayName} to bottom")
        move("Move ${second.displayName} to top")
        compose.onNodeWithTag("reset-aisles").performScrollTo().performClick()
        compose.onNodeWithText("Keep").performClick()
        compose.onNodeWithTag("reset-aisles").performClick()
        compose.onNodeWithText("Reset").performClick()
        assertEquals(listOf("aisle $second to 0", "aisle $second to ${UI.aisles.lastIndex}", "aisle $second to 0", "reset aisles"), events)
    }

    @Test
    fun metersReadAsOneSentence() {
        show()
        val list = compose.onNodeWithTag("settings")
        list.performScrollToNode(hasTestTag("spend"))
        compose.onNodeWithContentDescription("This month: $0.04 of $2.00").assertExists()
        compose.onNodeWithContentDescription("Today: 3 of 50 calls").assertExists()
        compose.onNodeWithText("Between $0 and $100").assertExists()
    }

    @Test
    fun tryAgainOnlyWhileTheWatchIsDown() {
        show(UI.copy(watchStatus = "Watch connected", watchCanRetry = false))
        compose.onNodeWithTag("watch-retry").assertDoesNotExist()
        assertTrue(watchCanRetry(WatchLinkState.DISCONNECTED, null))
        assertTrue(watchCanRetry(WatchLinkState.CONNECTED, "The watch app didn't answer"))
        assertFalse(watchCanRetry(WatchLinkState.APP_READY, null))
    }

    /** [hunt-23] A watch that is connected but whose app never answered is not "connected" as far as shopping goes. */
    @Test
    fun aWatchWhoseAppIsSilentSaysSo() {
        assertEquals("The watch app didn't answer", watchStatus(WatchLinkState.CONNECTED, "The watch app didn't answer"))
        assertEquals("Watch connected", watchStatus(WatchLinkState.CONNECTED, null))
        assertEquals("Watch connected", watchStatus(WatchLinkState.APP_READY, null))
    }

    @Test
    fun aSpinnerUntilTheSettingsAreRead() {
        show(SettingsUi())
        compose.onNodeWithTag("settings-loading").assertExists()
    }

    @Test
    fun keyLostNoticeShowsOnce() {
        show(UI.copy(keyLost = true))
        compose.onNodeWithText("Claude key removed").assertExists()
    }

    @Test
    fun recordLight() {
        show()
        compose.onRoot().captureRoboImage(Shots.path("settings-light.png"))
    }

    @Test
    fun recordDark() {
        show(UI.copy(hasKey = true, keyStatus = KeyStatus.OK), dark = true)
        compose.onNodeWithTag("settings").performScrollToNode(hasTestTag("spend"))
        compose.onRoot().captureRoboImage(Shots.path("settings-dark.png"))
    }
}
