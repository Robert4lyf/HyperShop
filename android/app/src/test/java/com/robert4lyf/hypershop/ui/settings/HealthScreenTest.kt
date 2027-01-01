package com.robert4lyf.hypershop.ui.settings

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.robert4lyf.hypershop.data.HealthAvailability
import com.robert4lyf.hypershop.data.HealthError
import com.robert4lyf.hypershop.data.HealthShare
import com.robert4lyf.hypershop.data.HealthStatus
import com.robert4lyf.hypershop.data.RemoveResult
import com.robert4lyf.hypershop.data.SyncResult
import com.robert4lyf.hypershop.testutil.Shots
import com.robert4lyf.hypershop.ui.theme.HyperShopTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.ZoneId

/**
 * Settings › Health Connect, the page on its own: what it says in each state it can be in, and what each control asks
 * for. Off, on, waiting, failing, not allowed, not there; nothing removed without being asked twice.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
class HealthScreenTest {
    @get:Rule val compose = createComposeRule()

    private val london = ZoneId.of("Europe/London")
    private val sent = Instant.parse("2027-01-14T13:05:00Z").toEpochMilli()
    private val events = ArrayList<String>()

    private fun ui(
        status: HealthStatus = HealthStatus(),
        availability: HealthAvailability = HealthAvailability.AVAILABLE,
        allowed: Boolean = true,
        loaded: Boolean = true,
        busy: Boolean = false,
        canOpen: Boolean = true,
    ) = HealthUi(loaded, availability, allowed, status, busy, canOpen, london)

    private val on = HealthStatus(enabled = true, shared = 12, lastSyncAt = sent, lastResult = SyncResult.DONE, verified = true)

    private fun show(
        ui: HealthUi,
        dark: Boolean = false,
        counts: Map<Int, Int> = mapOf(7 to 2, 30 to 9, 90 to 0),
    ) = compose.setContent {
        HyperShopTheme(dark = dark, dynamicColor = false) {
            HealthScreen(
                ui,
                onSwitch = { events += "switch $it" },
                onAllow = { events += "allow" },
                onSync = { events += "sync" },
                earlier = { counts },
                onEarlier = { events += "earlier $it" },
                onRemove = { events += "remove" },
                onOpen = { events += "open" },
                onBack = { events += "back" },
            )
        }
    }

    private fun state() = compose.onNodeWithTag("health-state")

    // ---- off ------------------------------------------------------------------------------

    @Test
    fun offItSaysExactlyWhatWouldBeSharedAndThatNothingIs() {
        show(ui())
        compose.onNodeWithTag("health-switch").assertIsOff().assertIsEnabled().assertHeightIsAtLeast(48.dp)
        state().assertTextEquals("Off. Nothing is shared.")
        for (line in HealthText.SHARED) compose.onNodeWithText(line).assertExists()
        // What it names, it names once and plainly.
        val all = HealthText.SHARED.joinToString(" ")
        for (word in listOf("energy", "protein", "carbohydrate", "fat", "fibre", "when you ate it", "never sent as 0", "estimates")) {
            assertTrue(word, all.contains(word))
        }
        for (word in listOf("name", "recipe", "shopping list")) assertTrue(word, HealthText.SHARED[2].contains(word))
        // Nothing to sync or backfill while it is off.
        compose.onNodeWithTag("health-sync").assertDoesNotExist()
        compose.onNodeWithTag("health-earlier").assertDoesNotExist()
        compose.onNodeWithTag("health-allow").assertDoesNotExist()
        compose.onRoot().captureRoboImage(Shots.path("health-off-light.png"))
        compose.onNodeWithTag("health-switch").performClick()
        assertEquals(listOf("switch true"), events)
    }

    @Test
    fun theSwitchIsASwitchNamedForWhatItDoesAndItsStateIsAnnounced() {
        show(ui())
        compose.onNodeWithTag("health-switch")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            .assertTextContains(HealthText.SWITCH)
        state().assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
    }

    @Test
    fun offAfterARestoreItSaysWhy() {
        show(ui(HealthStatus(stoppedBy = HealthShare.STOPPED_BY_RESTORE, shared = 3)))
        compose.onNodeWithTag("health-switch").assertIsOff()
        state().assertTextEquals("Off. It was turned off when a backup was restored. Turn it on to share the meals you log from now on.")
        compose.onNodeWithText("3 entries shared earlier are still in Health Connect.").assertExists()
    }

    // ---- on -------------------------------------------------------------------------------

    @Test
    fun onAndUpToDate() {
        show(ui(on))
        compose.onNodeWithTag("health-switch").assertIsOn()
        state().assertTextEquals("On. Up to date.")
        compose.onNodeWithText("12 entries in Health Connect.").assertExists()
        compose.onNodeWithText("Last sent 14 Jan, 13:05.").assertExists()
        compose.onRoot().captureRoboImage(Shots.path("health-on-light.png"))
        compose.onNodeWithTag("health-sync").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithTag("health-switch").performClick()
        assertEquals(listOf("sync", "switch false"), events)
    }

    @Test
    fun waitingFailingAndWhatIsNotSharedAreEachSaid() {
        show(ui(on.copy(waiting = 3, failing = 2, removedOutside = 1, notWritten = 4, verified = false)), dark = true)
        state().assertTextEquals("On. 2 meals couldn't be sent. HyperShop tries again when you open it, or tap Sync now.")
        compose.onNodeWithText("1 entry removed in Health Connect. HyperShop won't write it again.").assertExists()
        compose.onNodeWithText("4 meals not shared: nothing complete is known of them, or a figure is too large.").assertExists()
        compose.onNodeWithText("HyperShop can't check what Health Connect holds here, so it can't tell when an entry is removed there.")
            .assertExists()
        compose.onRoot().captureRoboImage(Shots.path("health-attention-dark.png"))
        assertEquals("On. 1 meal waiting to be sent.", HealthText.state(ui(on.copy(waiting = 1))))
        assertEquals(
            "On. 1 meal couldn't be sent. HyperShop tries again when you open it, or tap Sync now.",
            HealthText.state(ui(on.copy(waiting = 1, failing = 1))),
        )
    }

    @Test
    fun withThePermissionGoneItSaysSoAndOffersOnlyToAllowItAgain() {
        show(ui(on.copy(waiting = 2, lastResult = SyncResult.NO_PERMISSION), allowed = false))
        compose.onNodeWithTag("health-switch").assertIsOn()
        state().assertTextEquals("On, but Health Connect doesn't let HyperShop write nutrition now. Nothing is being shared.")
        compose.onNodeWithTag("health-sync").assertDoesNotExist()
        compose.onNodeWithTag("health-earlier").assertDoesNotExist()
        compose.onRoot().captureRoboImage(Shots.path("health-not-allowed-light.png"))
        compose.onNodeWithTag("health-allow").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("allow"), events)
    }

    @Test
    fun whatWasLeftAloneAndWhatIsHeldBackAreEachSaidWithWhatWouldChangeIt() {
        show(ui(on.copy(conflicts = 2, unverified = 3)))
        // Neither is "waiting to be sent": nothing is going to send them as things stand.
        state().assertTextEquals("On. Up to date.")
        compose.onNodeWithText(
            "2 entries in Health Connect are not what HyperShop last wrote (another install's, or from before a backup was " +
                "restored), so they were left as they are. To replace them: Remove from Health Connect, then Share earlier meals.",
        ).assertExists()
        compose.onNodeWithText(
            "3 meals from before wait until HyperShop has seen one of its own entries in Health Connect. Log a meal, and they follow.",
        ).assertExists()
        compose.onRoot().captureRoboImage(Shots.path("health-left-and-held-light.png"))
        assertEquals(
            "1 entry in Health Connect is not what HyperShop last wrote (another install's, or from before a backup was " +
                "restored), so it was left as it is. To replace it: Remove from Health Connect, then Share earlier meals.",
            HealthText.conflicts(1),
        )
        assertEquals(
            "1 meal from before is not shared: HyperShop can't check what Health Connect holds here, and won't write over what " +
                "it can't see.",
            HealthText.unverified(1, false),
        )
        assertEquals(
            "1 meal from before waits until HyperShop has seen one of its own entries in Health Connect. Log a meal, and it follows.",
            HealthText.unverified(1, null),
        )
    }

    @Test
    fun shareEarlierMealsSaysBeforehandWhereTheyCannotGoYet() {
        show(ui(on.copy(verified = null)))
        compose.onNodeWithTag("health-earlier").performClick()
        compose.onNodeWithTag("health-earlier-needs").assertTextEquals(HealthText.earlierNeeds(null)!!)
        assertEquals(null, HealthText.earlierNeeds(true))
        assertEquals(
            "HyperShop can't check what Health Connect holds here, so earlier meals won't be written.",
            HealthText.earlierNeeds(false),
        )
    }

    // ---- not there --------------------------------------------------------------------------

    @Test
    fun whereHealthConnectIsNotItSaysSoAndNothingCanBeTapped() {
        show(ui(availability = HealthAvailability.UNSUPPORTED, allowed = false, canOpen = false))
        state().assertTextEquals("Health Connect isn't on this phone, so meals can't be shared.")
        compose.onNodeWithTag("health-switch").assertIsOff().assertIsNotEnabled()
        for (tag in listOf("health-sync", "health-earlier", "health-allow", "health-remove", "health-open")) {
            compose.onNodeWithTag(tag).assertDoesNotExist()
        }
        // What would be shared is still said: it is what the page is for.
        compose.onNodeWithText(HealthText.SHARED[0]).assertExists()
        compose.onRoot().captureRoboImage(Shots.path("health-unsupported-light.png"))
        assertEquals(
            "Health Connect needs an update before meals can be shared.",
            HealthText.state(ui(availability = HealthAvailability.NEEDS_UPDATE)),
        )
    }

    @Test
    fun beforeHealthConnectHasAnsweredNothingCanBeTapped() {
        show(ui(loaded = false))
        state().assertTextEquals("")
        compose.onNodeWithTag("health-switch").assertIsNotEnabled()
        compose.onNodeWithTag("health-remove").assertDoesNotExist()
    }

    @Test
    fun whileSomethingIsUnderWayNothingElseCanBeAsked() {
        show(ui(on, busy = true))
        compose.onNodeWithTag("health-switch").assertIsNotEnabled()
        for (tag in listOf("health-sync", "health-earlier", "health-remove")) compose.onNodeWithTag(tag).assertIsNotEnabled()
    }

    // ---- asked twice ------------------------------------------------------------------------

    @Test
    fun removingIsAskedAgainAndSaysWhatItWillAndWillNotTouch() {
        show(ui(on))
        compose.onNodeWithTag("health-remove").performScrollTo().performClick()
        assertTrue(events.isEmpty())
        compose.onNodeWithText("Remove from Health Connect?").assertExists()
        compose.onNode(hasText("Deletes the entries HyperShop wrote, and turns sharing off.", substring = true)).assertExists()
        compose.onNode(hasText("Nothing else in Health Connect is touched", substring = true)).assertExists()
        compose.onNode(isDialog()).captureRoboImage(Shots.path("health-remove-light.png"))
        compose.onNodeWithText("Keep").assertHeightIsAtLeast(48.dp).performClick()
        assertTrue(events.isEmpty())
        compose.onNodeWithTag("health-remove").performClick()
        compose.onNodeWithTag("health-remove-confirm").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("remove"), events)
        compose.onNodeWithTag("health-open").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("remove", "open"), events)
    }

    @Test
    fun shareEarlierMealsSaysHowManyAndSendsNothingUntilShare() {
        show(ui(on))
        compose.onNodeWithTag("health-earlier").performClick()
        assertTrue(events.isEmpty())
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("The last 7 days · 2 meals")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("The last 30 days · 9 meals").assertExists()
        compose.onNodeWithText("The last 90 days · 0 meals").assertExists()
        compose.onNode(isDialog()).captureRoboImage(Shots.path("health-earlier-light.png"))
        // A range with nothing in it cannot be shared.
        compose.onNodeWithTag("health-earlier-90").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithTag("health-earlier-confirm").assertIsNotEnabled()
        compose.onNodeWithTag("health-earlier-30").performClick()
        compose.onNodeWithTag("health-earlier-confirm").assertIsEnabled().performClick()
        assertEquals(listOf("earlier 30"), events)
        compose.onNodeWithText("Share earlier meals").assertExists()
    }

    // ---- small and large --------------------------------------------------------------------

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h568dp-xhdpi", fontScale = 2f)
    fun onASmallScreenWithLargeTextEverythingCanBeReached() {
        show(ui(on.copy(waiting = 3, failing = 2, removedOutside = 1)), dark = true)
        compose.onRoot().captureRoboImage(Shots.path("health-small-large-text-dark.png"))
        compose.onNodeWithTag("health-switch").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        state().performScrollTo().assertIsDisplayed()
        for (tag in listOf("health-sync", "health-earlier", "health-remove", "health-open")) {
            compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
    }

    // ---- the words --------------------------------------------------------------------------

    @Test
    fun whatItSaysAfterEachThingAsked() {
        assertEquals("Up to date", HealthText.synced(SyncResult.DONE))
        assertEquals("Up to date", HealthText.synced(SyncResult.IDLE))
        assertEquals("Couldn't send everything. It will be tried again.", HealthText.synced(SyncResult.FAILED))
        assertEquals("Sending the rest", HealthText.synced(SyncResult.MORE))
        assertEquals("Health Connect doesn't let HyperShop write nutrition now", HealthText.synced(SyncResult.NO_PERMISSION))
        assertEquals("Sharing is off. Removed 3 entries from Health Connect.", HealthText.removed(RemoveResult(3, complete = true)))
        assertEquals("Sharing is off. Removed 1 entry from Health Connect.", HealthText.removed(RemoveResult(1, complete = true)))
        // It went through, and nothing shows that nothing is left: said, with where to look.
        assertEquals(
            "Sharing is off. Removed 2 entries. HyperShop couldn't check that none are left: look in Health Connect.",
            HealthText.removed(RemoveResult(2, complete = false)),
        )
        assertEquals(
            "Sharing is off. Removed 2 entries; 1 may still be there. Open Health Connect to remove what is left.",
            HealthText.removed(RemoveResult(2, complete = false, retained = 1)),
        )
        assertEquals(
            "Sharing is off. HyperShop can't remove its entries now: open Health Connect to remove them.",
            HealthText.removed(RemoveResult(0, complete = false, error = HealthError.NO_PERMISSION)),
        )
        assertEquals(
            "Sharing is off. Removed 50 entries; the rest couldn't be removed. Try again.",
            HealthText.removed(RemoveResult(50, complete = false, error = HealthError.TRANSIENT)),
        )
        assertEquals("No earlier meals to share", HealthText.earlier(0))
        assertEquals("Sharing 1 meal from earlier", HealthText.earlier(1))
    }

    @Test
    fun nothingOnThePageIsAdviceATargetOrAVerdict() {
        val states =
            listOf(
                ui(),
                ui(on),
                ui(on.copy(waiting = 3, failing = 2, removedOutside = 1, notWritten = 4, verified = false)),
                ui(on.copy(conflicts = 2, unverified = 3)),
                ui(on.copy(conflicts = 1, unverified = 1, verified = false)),
                ui(on, allowed = false),
                ui(availability = HealthAvailability.UNSUPPORTED),
                ui(HealthStatus(stoppedBy = HealthShare.STOPPED_BY_RESTORE)),
            )
        val said = states.flatMap { listOf(HealthText.state(it)) + HealthText.details(it) } + HealthText.SHARED
        for (word in listOf("goal", "target", "should", "recommend", "too much", "too little", "healthy", "calorie budget", "total")) {
            assertFalse(word, said.any { it.contains(word, ignoreCase = true) })
        }
        // No figure of any meal is ever on this page: counts only.
        assertFalse(said.any { it.contains("kcal") })
    }
}
