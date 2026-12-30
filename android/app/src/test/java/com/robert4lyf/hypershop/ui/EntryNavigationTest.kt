package com.robert4lyf.hypershop.ui

import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.EntryRequest
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.di.Startup
import com.robert4lyf.hypershop.testutil.Photos.saved
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.testutil.awaitTrue
import com.robert4lyf.hypershop.testutil.readyJob
import com.robert4lyf.hypershop.ui.theme.HyperShopTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The widget's and launcher's requests through the real app shell and its navigation: the list request opens
 * Shopping as it is, the Add request opens it with the field focused, from a cold start or another tab, and a
 * focus is never repeated later.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class EntryNavigationTest {
    @get:Rule val compose = createComposeRule()

    private lateinit var nav: NavHostController

    /**
     * The window in touch mode, as a phone is when tapped. Robolectric's taps reach the view without passing its root, so
     * it never leaves the mode it started in (not touch): there Android re-focuses the window whenever a focused node
     * goes, and which control it lands on depends on the order tests ran in. On a phone, in touch mode, it does not.
     */
    private fun touchMode(v: android.view.View) {
        val root = v.rootView.parent ?: return
        runCatching {
            root.javaClass.getDeclaredMethod(
                "ensureTouchMode",
                Boolean::class.javaPrimitiveType,
            ).apply { isAccessible = true }.invoke(root, true)
        }
    }

    private fun show(c: AppContainer) =
        compose.setContent {
            nav = rememberNavController()
            val v = androidx.compose.ui.platform.LocalView.current
            androidx.compose.runtime.SideEffect { touchMode(v) }
            HyperShopTheme(dynamicColor = false) { HyperShopApp(c, nav) }
        }

    private fun route() = nav.currentBackStackEntry?.destination?.route

    /** Idles the main looper while it waits (as [awaitRoute]): the list's first read lands there. */
    private fun waitFor(tag: String) {
        val end = System.currentTimeMillis() + 10_000
        while (compose.onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().isEmpty()) {
            check(System.currentTimeMillis() < end) { "\"$tag\" never appeared; route ${route()}" }
            compose.waitForIdle()
            Thread.sleep(20)
        }
    }

    /** The request is handled on the main looper, which waitUntil alone does not run: idle it while waiting. */
    private fun awaitRoute(want: String) {
        val end = System.currentTimeMillis() + 10_000
        while (route() != want) {
            check(System.currentTimeMillis() < end) { "still on ${route()}, waiting for $want" }
            compose.waitForIdle()
            Thread.sleep(20)
        }
        compose.waitForIdle()
    }

    private fun settle() {
        // The start-up choice of tab reads the database off the main thread; give it time to have its say.
        Thread.sleep(300)
        compose.waitForIdle()
    }

    @Test
    fun aListTapOnAColdStartOpensShoppingAsItIsEvenForAReturningUserWithAnEmptyList() {
        val c = TestContainer.create()
        // A returning user with nothing to buy normally opens on This week (X.10); the widget asked for the list.
        c.saved("Weeknight chilli")
        c.entryRequests.tryEmit(EntryRequest.LIST)
        show(c)
        waitFor("add-item")
        settle()
        assertEquals(Routes.LIST, route())
        compose.onNodeWithTag("add-item").assertIsNotFocused()
        assertEquals(emptyList<EntryRequest>(), c.entryRequests.replayCache)
    }

    @Test
    fun launchOpensWhereTheAppWasLeftNotWhereTheEmptyListPointsAndSettingsIsTheGear() {
        val c = TestContainer.create()
        // A returning user with nothing to buy used to be moved to This week (X.10). Now a first launch is the list.
        c.saved("Weeknight chilli")
        show(c)
        waitFor("add-item")
        settle()
        assertEquals(Routes.LIST, route())
        // Recipes, then Settings from its gear: a screen of its own, with no tab bar, and Back returns to Recipes.
        compose.onNodeWithTag("tab-${Routes.RECIPES}").performClick()
        awaitRoute(Routes.RECIPES)
        // Step AA: with recipes saved, the header becomes one compact row once the library has loaded; the gear moves.
        waitFor("recipes-title")
        compose.waitForIdle()
        compose.onNodeWithTag("open-settings").performClick()
        awaitRoute(Routes.SETTINGS)
        compose.onNodeWithTag("tab-${Routes.LIST}").assertDoesNotExist()
        compose.onNodeWithTag("settings-back").performClick()
        awaitRoute(Routes.RECIPES)
        // Remembered for the next launch.
        compose.waitUntil(5_000) { runBlocking { c.settings.lastTab.first() } == Routes.RECIPES }
    }

    /** Turned, or closed and opened again by Android, on the tab it didn't start on: the first tap on the other did nothing. */
    @Test
    fun aTabWorksAtTheFirstTapAfterTheScreenIsRestored() {
        val c = TestContainer.create()
        val turn = StateRestorationTester(compose)
        turn.setContent {
            nav = rememberNavController()
            HyperShopTheme(dynamicColor = false) { HyperShopApp(c, nav) }
        }
        waitFor("add-item")
        compose.onNodeWithTag("tab-${Routes.RECIPES}").performClick()
        awaitRoute(Routes.RECIPES)
        compose.waitUntil(5_000) { runBlocking { c.settings.lastTab.first() } == Routes.RECIPES }
        turn.emulateSavedInstanceStateRestore()
        awaitRoute(Routes.RECIPES)
        settle()
        assertEquals(Routes.LIST, nav.graph.startDestinationRoute)
        compose.onNodeWithTag("tab-${Routes.LIST}").performClick()
        settle()
        assertEquals(Routes.LIST, route())
    }

    /** The second tap of two on Settings' arrow, while it goes, took the tab below too and left a blank screen. */
    @Test
    fun aDoubleTapOnABackArrowGoesBackOnce() {
        val c = TestContainer.create()
        show(c)
        waitFor("add-item")
        compose.onNodeWithTag("open-settings").performClick()
        awaitRoute(Routes.SETTINGS)
        waitFor("settings-back")
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("settings-back").performClick()
        compose.mainClock.advanceTimeBy(64)
        // Still on its way out, so there to be tapped.
        compose.onNodeWithTag("settings-back").performClick()
        compose.mainClock.autoAdvance = true
        settle()
        assertEquals(listOf(Routes.LIST), nav.currentBackStack.value.mapNotNull { it.destination.route })
        compose.onNodeWithTag("add-item").assertExists()
    }

    @Test
    fun theNextLaunchRestoresTheLastMainDestination() {
        val c = TestContainer.create()
        runBlocking { c.settings.setLastTab(Routes.RECIPES) }
        show(c)
        awaitRoute(Routes.RECIPES)
        // Started there, not shown the list first and moved: Recipes is the graph's start and the list never opened.
        assertEquals(Routes.RECIPES, nav.graph.startDestinationRoute)
        assertEquals(listOf(Routes.RECIPES), nav.currentBackStack.value.mapNotNull { it.destination.route })
        // Tabs still switch, one deep, and back to Recipes.
        compose.onNodeWithTag("tab-${Routes.LIST}").performClick()
        awaitRoute(Routes.LIST)
        compose.onNodeWithTag("tab-${Routes.RECIPES}").performClick()
        awaitRoute(Routes.RECIPES)
        assertEquals(listOf(Routes.RECIPES), nav.currentBackStack.value.mapNotNull { it.destination.route })
    }

    @Test
    fun aRememberedMealsTabFromBeforeOpensTheList() {
        // Step Z: Meals went; a "meals" saved by Step Q falls back to the list, and there are two tabs.
        val c = TestContainer.create()
        runBlocking { c.settings.setLastTab("meals") }
        show(c)
        awaitRoute(Routes.LIST)
        assertEquals(Routes.LIST, nav.graph.startDestinationRoute)
        compose.onNodeWithTag("tab-meals").assertDoesNotExist()
        compose.onNodeWithTag("tab-${Routes.RECIPES}").assertExists()
        // The list loaded and the destination remembered before the test ends, so none of this test's database work is
        // still running when the next test's container starts (KNOWN_ISSUES #35).
        waitFor("add-item")
        compose.waitUntil(5_000) { runBlocking { c.settings.lastTab.first() } == Routes.LIST }
        compose.waitForIdle()
    }

    @Test
    fun aRecipeAlreadyWaitingForItsReviewOpensOnceTheAppIsThere() {
        // As when the phone is turned with a second shared recipe waiting: the screens are made afresh, and the queue is not.
        val c = TestContainer.create()
        val job = runBlocking { c.readyJob("2 onions") }
        c.queueReview(job)
        show(c)
        awaitRoute(Routes.REVIEW)
        assertEquals(emptyList<Long>(), c.pendingReviews.value)
    }

    @Test
    fun anAddRequestWaitsForStartUpThenFocusesTheField() {
        val c = TestContainer.create(ready = false)
        c.entryRequests.tryEmit(EntryRequest.ADD)
        show(c)
        compose.onNodeWithTag("startup").assertExists()
        compose.onNodeWithTag("add-item").assertDoesNotExist()
        c.startUp()
        awaitTrue { c.startup.value == Startup.Ready }
        waitFor("add-item")
        compose.waitForIdle()
        compose.onNodeWithTag("add-item").assertIsFocused()
        assertEquals(Routes.LIST, route())
    }

    @Test
    fun fromAnotherTabAddFocusesTheFieldOnceAndListOpensWithoutFocus() {
        val c = TestContainer.create()
        show(c)
        waitFor("add-item")
        compose.onNodeWithTag("tab-${Routes.RECIPES}").performClick()
        awaitRoute(Routes.RECIPES)
        // The widget's preview while the app is open on another tab.
        c.entryRequests.tryEmit(EntryRequest.LIST)
        awaitRoute(Routes.LIST)
        waitFor("add-item")
        compose.onNodeWithTag("add-item").assertIsNotFocused()
        // Add item from Recipes.
        compose.onNodeWithTag("tab-${Routes.RECIPES}").performClick()
        awaitRoute(Routes.RECIPES)
        c.entryRequests.tryEmit(EntryRequest.ADD)
        awaitRoute(Routes.LIST)
        waitFor("add-item")
        compose.waitForIdle()
        compose.onNodeWithTag("add-item").assertIsFocused()
        // Away and back by the tabs: the request was used up, so the field is not focused again.
        compose.onNodeWithTag("tab-${Routes.RECIPES}").performClick()
        awaitRoute(Routes.RECIPES)
        compose.onNodeWithTag("tab-${Routes.LIST}").performClick()
        awaitRoute(Routes.LIST)
        waitFor("add-item")
        compose.waitForIdle()
        compose.onNodeWithTag("add-item").assertIsNotFocused()
    }
}
