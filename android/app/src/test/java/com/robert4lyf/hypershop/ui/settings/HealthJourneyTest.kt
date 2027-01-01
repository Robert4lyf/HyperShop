package com.robert4lyf.hypershop.ui.settings

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.navigation.compose.rememberNavController
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.robert4lyf.hypershop.EntryRequest
import com.robert4lyf.hypershop.core.health.HealthContract
import com.robert4lyf.hypershop.core.nutrition.EatenAt
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.Nutrient
import com.robert4lyf.hypershop.data.HealthError
import com.robert4lyf.hypershop.data.HealthShare
import com.robert4lyf.hypershop.data.LogRequest
import com.robert4lyf.hypershop.data.LogResult
import com.robert4lyf.hypershop.data.LoggedMeal
import com.robert4lyf.hypershop.data.MealLog
import com.robert4lyf.hypershop.data.MealSource
import com.robert4lyf.hypershop.data.SyncResult
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.testutil.FakeHealthLink
import com.robert4lyf.hypershop.testutil.Shots
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.testutil.ticking
import com.robert4lyf.hypershop.ui.HyperShopApp
import com.robert4lyf.hypershop.ui.Routes
import com.robert4lyf.hypershop.ui.theme.HyperShopTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicLong

/**
 * Sharing with Health Connect the way it is used: the app itself, from its own first screen, with a fake Health
 * Connect behind it. Turned on by its switch and by nothing else; a meal logged, changed, deleted and brought back on
 * the meal log's own screens turning up there; the permission refused and taken away; a failure that waits for the app
 * to come back; a restore. The meal log's own flow is what it was throughout.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
class HealthJourneyTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val london = ZoneId.of("Europe/London")
    private val today = LocalDate.of(2027, 1, 14)
    private val zoneBefore = TimeZone.getDefault()
    private val fake = FakeHealthLink()

    /** Minutes the test has let pass, on top of the clock's own ticking. */
    private val later = AtomicLong(0)
    private var ids = 0

    @Before
    fun up() {
        TimeZone.setDefault(TimeZone.getTimeZone(london))
    }

    @After
    fun down() {
        TimeZone.setDefault(zoneBefore)
    }

    private fun container(health: FakeHealthLink? = fake): AppContainer {
        val tick = ticking(today.atTime(13, 5).atZone(london).toInstant().toEpochMilli())
        val clock = { tick() + later.get() * 60_000 }
        val c =
            if (health == null) {
                TestContainer.create(
                    clock = clock,
                    ready = false,
                )
            } else {
                TestContainer.create(clock = clock, ready = false, health = health)
            }
        // The app's own start-up: the sync is started by it, once it is ready, and by nothing else.
        c.startUp()
        runBlocking { c.awaitReady() }
        return c
    }

    private fun launch(c: AppContainer) =
        compose.setContent {
            // Health Connect's permission screen is the fake's: shown, it is counted and answered as the test says.
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides fake.screen) {
                HyperShopTheme(dynamicColor = false) { HyperShopApp(c, rememberNavController()) }
            }
        }

    private fun wait(tag: String) =
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    private fun waitText(
        text: String,
        substring: Boolean = false,
    ) = compose.waitUntil(10_000) {
        compose.onAllNodes(hasText(text, substring = substring), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitFor(done: () -> Boolean) =
        compose.waitUntil(10_000) {
            compose.waitForIdle()
            done()
        }

    private fun status(c: AppContainer) = runBlocking { c.health.status.first() }

    private fun live(c: AppContainer) = runBlocking { c.db.dao().allMealLog() }.filter { it.deletedAt == null }.mapNotNull(MealLog::read)

    private fun toHealth() {
        wait("open-settings")
        compose.onNodeWithTag("open-settings").performClick()
        wait("settings")
        compose.waitUntil(
            10_000,
        ) { runCatching { compose.onNodeWithTag("settings").performScrollToNode(hasTestTag("open-health")) }.isSuccess }
        compose.onNodeWithTag("open-health").performClick()
        wait("health")
        compose.waitUntil(10_000) {
            compose.onAllNodes(
                hasText("Off.", substring = true) or hasText("On", substring = true) or hasText("Health Connect isn't", substring = true),
            ).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun backToTabs() {
        Espresso.pressBack()
        wait("settings")
        Espresso.pressBack()
        wait("tab-${Routes.RECIPES}")
    }

    private fun toMealLog() {
        wait("tab-${Routes.RECIPES}")
        compose.onNode(hasTestTag("tab-${Routes.RECIPES}"), useUnmergedTree = true).performClick()
        wait("meals")
        compose.onNodeWithTag("meals").performClick()
        wait("meal-log")
    }

    /** "+", "Something else", a name and its energy, "Log": the meal log's own way, untouched. */
    private fun logOnScreen(
        name: String,
        kcal: String,
    ) {
        compose.onNodeWithTag("meals-add").performClick()
        wait("meal-picker")
        compose.onNodeWithTag("pick-other").performClick()
        wait("log-meal-form")
        compose.onNodeWithTag("log-other-name").performTextInput(name)
        compose.onNodeWithTag("log-typed-ENERGY").performScrollTo().performTextInput(kcal)
        compose.onNodeWithTag("log-confirm").performClick()
        waitText("Logged 1 portion of $name")
    }

    /** A meal logged by the meal log's own store, as its screens do it. */
    private fun log(
        c: AppContainer,
        name: String = "Soup",
        kcal: String = "400",
    ): LoggedMeal =
        runBlocking {
            val source = MealSource.Other(name, mapOf(Nutrient.ENERGY to Exact.parseDecimal(kcal)))
            val at = EatenAt.of(today, LocalTime.of(12, 0), london)
            (
                c.meals.log(
                    LogRequest("00000000-0000-4000-a000-%012d".format(ids++), source, at, Exact.ONE, c.meals.preview(source)!!),
                ) as LogResult.Logged
            ).meal
        }

    private fun on(c: AppContainer) =
        runBlocking {
            fake.permission = true
            assertTrue(c.health.enable())
        }

    // ---- turned on by its switch, and by nothing else ----------------------------------------

    @Test
    fun offUntilItsSwitchIsTappedAndThenWhatIsLoggedChangedDeletedAndBroughtBackIsInHealthConnect() {
        val c = container()
        launch(c)
        // Sharing is off: a meal is logged as it always was, and nothing is asked of Health Connect.
        toMealLog()
        logOnScreen("Before", "100")
        waitFor { live(c).size == 1 }
        assertTrue(fake.calls.isEmpty())
        Espresso.pressBack()

        toHealth()
        // Opening the page asks for nothing.
        assertEquals(0, fake.asked)
        compose.onNodeWithTag("health-switch").assertIsOff()
        compose.onNodeWithTag("health-state").assertTextEquals("Off. Nothing is shared.")
        compose.onRoot().captureRoboImage(Shots.path("health-journey-off-light.png"))
        // The switch is what asks; the answer is yes.
        compose.onNodeWithTag("health-switch").performClick()
        waitFor { status(c).enabled }
        assertEquals(1, fake.asked)
        waitText("On. Up to date.")
        compose.onNodeWithTag("health-switch").assertIsOn()
        // Nothing logged before it was on is sent.
        assertTrue(fake.held().isEmpty())
        assertEquals(0, fake.changes)
        backToTabs()

        toMealLog()
        logOnScreen("Flapjack", "250")
        waitFor { fake.held().size == 1 }
        val meal = live(c).single { it.name == "Flapjack" }
        val first = fake.held().single()
        assertEquals(HealthContract.clientRecordId(meal.id), first.clientRecordId)
        assertEquals(Exact.of(250), first.energyKcal)
        // Typed with nothing for them: not known, and not sent as nought.
        assertEquals(listOf(null, null, null, null), listOf(first.proteinG, first.carbohydrateG, first.fatG, first.fibreG))
        assertEquals(meal.at.instant.toEpochMilli(), first.endMillis)

        // Changed on the meal's own page: two portions.
        compose.onNodeWithTag("meal-${meal.id}").performClick()
        compose.onNodeWithTag("eaten-2").performClick()
        compose.onNodeWithTag("meal-save").performClick()
        waitFor { fake.held().singleOrNull()?.energyKcal == Exact.of(500) }
        assertTrue(fake.held().single().version > first.version)

        // Deleted: gone from Health Connect. Undo: back.
        compose.onNodeWithTag("meal-${meal.id}").performClick()
        compose.onNodeWithTag("meal-delete").performScrollTo().performClick()
        waitFor { fake.held().isEmpty() }
        waitText("Undo")
        compose.onNodeWithText("Undo").performClick()
        waitFor { fake.held().size == 1 }
        assertEquals(Exact.of(500), fake.held().single().energyKcal)
        assertEquals(1, status(c).shared)
        // The one from before is still the log's alone.
        assertNull(runBlocking { c.db.dao().healthLedger(live(c).single { it.name == "Before" }.id) })
    }

    @Test
    fun refusedItStaysOffSaysSoAndSharesNothing() {
        fake.grants = false
        val c = container()
        launch(c)
        toHealth()
        compose.onNodeWithTag("health-switch").performClick()
        waitText(HealthText.NOT_ALLOWED)
        assertEquals(1, fake.asked)
        compose.onNodeWithTag("health-switch").assertIsOff()
        compose.onNodeWithTag("health-state").assertTextEquals("Off. Nothing is shared.")
        assertFalse(status(c).enabled)
        log(c)
        compose.waitForIdle()
        assertEquals(0, fake.changes)
        // Nothing asks again on its own: not the page, not coming back to it.
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        assertEquals(1, fake.asked)
    }

    @Test
    fun withNoHealthConnectThePageSaysSoAndNothingCanBeTurnedOn() {
        val c = container(health = null)
        launch(c)
        toHealth()
        compose.onNodeWithTag("health-state").assertTextEquals("Health Connect isn't on this phone, so meals can't be shared.")
        compose.onNodeWithTag("health-switch").assertIsOff().assertIsNotEnabled()
        compose.onNodeWithTag("health-remove").assertDoesNotExist()
        assertFalse(status(c).enabled)
        log(c)
        compose.waitForIdle()
        assertEquals(0, runBlocking { c.db.dao().allHealthLedger() }.size)
    }

    // ---- the permission taken away ----------------------------------------------------------

    @Test
    fun withThePermissionTakenAwayThePageSaysSoAndAllowAgainSendsWhatWaited() {
        val c = container()
        on(c)
        launch(c)
        // Taken away in Health Connect, behind the app's back.
        fake.permission = false
        val meal = log(c)
        waitFor { status(c).lastResult == SyncResult.NO_PERMISSION }
        assertEquals(0, fake.changes)
        assertEquals(1, status(c).waiting)
        toHealth()
        waitText("On, but Health Connect doesn't let HyperShop write nutrition now. Nothing is being shared.")
        // It is not asked for unprompted.
        assertEquals(0, fake.asked)
        compose.onNodeWithTag("health-sync").assertDoesNotExist()
        compose.onNodeWithTag("health-allow").performClick()
        waitFor { fake.held().size == 1 }
        assertEquals(1, fake.asked)
        assertEquals(HealthContract.clientRecordId(meal.id), fake.held().single().clientRecordId)
        waitText("On. Up to date.")
    }

    // ---- failing, and coming back -----------------------------------------------------------

    @Test
    fun whatCouldNotBeSentWaitsAndGoesWhenTheAppComesBackOrOnSyncNow() {
        val c = container()
        on(c)
        launch(c)
        fake.failures += HealthError.TRANSIENT
        log(c)
        waitFor { status(c).failing == 1 }
        assertTrue(fake.held().isEmpty())
        val sends = { fake.calls.count { it.startsWith("upsert") } }
        assertEquals(1, sends())
        // Away and back at once: its minute has not passed, so nothing is sent, and Health Connect is not even asked.
        val calls = fake.calls.size
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        waitFor { !c.foreground.value }
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        waitFor { c.foreground.value }
        compose.waitForIdle()
        assertEquals(calls, fake.calls.size)
        // Away: a second meal is logged (an Undo's snackbar can outlive the screen), and nothing is sent.
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        waitFor { !c.foreground.value }
        later.set(2)
        log(c, "Later")
        compose.waitForIdle()
        assertEquals(1, sends())
        assertEquals(2, status(c).waiting)
        // Back: both go.
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        waitFor { fake.held().size == 2 }
        assertEquals(0, status(c).waiting)

        // "Sync now" does not wait for a failure's time.
        fake.failures += HealthError.TRANSIENT
        log(c, "Third")
        waitFor { status(c).failing == 1 }
        toHealth()
        waitText("On. 1 meal couldn't be sent. HyperShop tries again when you open it, or tap Sync now.")
        compose.onRoot().captureRoboImage(Shots.path("health-journey-failing-light.png"))
        compose.onNodeWithTag("health-sync").performClick()
        waitFor { fake.held().size == 3 }
        waitText("On. Up to date.")
        compose.onNodeWithText("3 entries in Health Connect.").assertExists()
        compose.onRoot().captureRoboImage(Shots.path("health-journey-on-light.png"))
    }

    // ---- earlier meals, and taking them out again ---------------------------------------------

    @Test
    fun earlierMealsAreSharedOnlyWhenAskedAndRemoveTakesOutOnlyWhatHyperShopWrote() {
        val c = container()
        log(c, "One")
        log(c, "Two")
        launch(c)
        toHealth()
        compose.onNodeWithTag("health-switch").performClick()
        waitText("On. Up to date.")
        assertTrue(fake.held().isEmpty())
        compose.onNodeWithTag("health-earlier").performClick()
        waitText("The last 7 days · 2 meals")
        // Nothing of HyperShop's has been seen in Health Connect yet, and the dialog says what that means.
        compose.onNodeWithTag("health-earlier-needs").assertTextEquals(HealthText.earlierNeeds(null)!!)
        // Looking at the ranges sends nothing.
        assertEquals(0, fake.changes)
        compose.onNodeWithTag("health-earlier-confirm").performClick()
        // An empty Health Connect cannot yet be told from one that shows HyperShop nothing: they are held back, and said to be.
        waitText(HealthText.unverified(2, null))
        assertTrue(fake.held().isEmpty())
        assertEquals(0, fake.changes)
        compose.onRoot().captureRoboImage(Shots.path("health-journey-held-light.png"))
        // A meal logged now is HyperShop's own and goes; once it is seen there, the two from before follow by themselves.
        log(c, "Three")
        waitFor { fake.held().size == 3 }
        waitText("3 entries in Health Connect.")
        assertEquals(0, status(c).unverified)

        // Something in Health Connect that is not a meal of HyperShop's.
        val other = fake.held().first().copy(clientRecordId = "not.a.hypershop.meal")
        fake.records[other.clientRecordId] = other
        // A message lies over the foot of the page, and under the test runner a message never times out
        // (KNOWN_ISSUES 82): the button is pressed as TalkBack presses it, not by a tap through it.
        compose.onNodeWithTag("health-remove").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        wait("health-remove-confirm")
        // Nothing goes until it is confirmed.
        assertEquals(4, fake.held().size)
        compose.onNodeWithTag("health-remove-confirm").performClick()
        waitFor { fake.held().size == 1 }
        assertEquals(other, fake.held().single())
        waitText("Off. Nothing is shared.")
        assertFalse(status(c).enabled)
        assertEquals(3, live(c).size)
    }

    // ---- a restore ---------------------------------------------------------------------------

    @Test
    fun aRestoreTurnsSharingOffSendsNothingAndThePageSaysWhy() {
        val c = container()
        on(c)
        log(c)
        launch(c)
        waitFor { fake.held().size == 1 }
        val backup = runBlocking { c.repository.exportBackup() }
        log(c, "After the backup")
        waitFor { fake.held().size == 2 }
        val held = fake.held()
        val calls = fake.calls.size
        assertEquals(emptyList<String>(), runBlocking { c.repository.restoreBackup(backup, c.epochMarker) })
        toHealth()
        waitText("Off. It was turned off when a backup was restored. Turn it on to share the meals you log from now on.")
        compose.onNodeWithTag("health-switch").assertIsOff()
        compose.onNodeWithText("2 entries shared earlier are still in Health Connect.").assertExists()
        compose.onRoot().captureRoboImage(Shots.path("health-journey-restored-light.png"))
        assertEquals(HealthShare.STOPPED_BY_RESTORE, status(c).stoppedBy)
        assertEquals(held, fake.held())
        assertEquals(calls, fake.calls.size)
        // Turned on again, by its switch: still nothing is sent for the restore's sake.
        compose.onNodeWithTag("health-switch").performClick()
        waitText("On. Up to date.")
        assertEquals(held, fake.held())
        assertEquals(0, fake.asked)
    }

    // ---- Health Connect's own link -----------------------------------------------------------

    @Test
    fun healthConnectsHowThisAppUsesYourDataOpensThePageThatSaysIt() {
        assertEquals(EntryRequest.HEALTH, EntryRequest.from(android.content.Intent("android.intent.action.VIEW_PERMISSION_USAGE")))
        val c = container()
        c.entryRequests.tryEmit(EntryRequest.HEALTH)
        launch(c)
        wait("health")
        compose.onNodeWithText(HealthText.SHARED[0]).assertExists()
        assertEquals(0, fake.asked)
        assertFalse(status(c).enabled)
    }
}
