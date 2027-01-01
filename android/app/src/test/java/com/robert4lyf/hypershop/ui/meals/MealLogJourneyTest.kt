package com.robert4lyf.hypershop.ui.meals

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.compose.rememberNavController
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.robert4lyf.hypershop.core.model.ParsedBy
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.FigureSource
import com.robert4lyf.hypershop.core.nutrition.MealKind
import com.robert4lyf.hypershop.core.nutrition.Nutrient
import com.robert4lyf.hypershop.core.nutrition.NutritionCalculator
import com.robert4lyf.hypershop.core.nutrition.NutritionEdits
import com.robert4lyf.hypershop.core.nutrition.PortionsEdit
import com.robert4lyf.hypershop.core.parse.RuleParser
import com.robert4lyf.hypershop.data.FreezerEntryEntity
import com.robert4lyf.hypershop.data.MealLog
import com.robert4lyf.hypershop.data.MealLogEntity
import com.robert4lyf.hypershop.di.AppContainer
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone

/**
 * The meal log the way it is used: the app itself, from its own first screen. A meal logged from a recipe's page, from
 * the cooking view and from the freezer; seen in the log, changed, deleted and brought back; a tap too many, a review
 * that outlives a restart, and a recipe changed behind an open review. With the recipe on the shopping list and in the
 * week's plan throughout, which are exactly as they were at the end. No network, no key; the recipe is made up.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
class MealLogJourneyTest {
    @get:Rule val compose = createComposeRule()

    private val london = ZoneId.of("Europe/London")
    private val today = LocalDate.of(2027, 1, 14)
    private val cake = "https://example.com/cake"
    private val lines = listOf("400g plain flour", "100g butter", "200g caster sugar")
    private val zoneBefore = TimeZone.getDefault()

    @Before
    fun up() {
        TimeZone.setDefault(TimeZone.getTimeZone(london))
    }

    @After
    fun down() {
        TimeZone.setDefault(zoneBefore)
    }

    /** Cake saved, on the list for this week with one thing of it bought; the clock at five past one on 14 January. */
    private fun saved(): AppContainer {
        val c = TestContainer.create(clock = ticking(today.atTime(13, 5).atZone(london).toInstant().toEpochMilli()))
        runBlocking {
            c.awaitReady()
            val parser = RuleParser(c.catalog)
            val s =
                c.repository.storeRecipe(
                    cake, "Cake", 4, UnitLocale.METRIC, "WEB", ParsedBy.RULES, null, false,
                    lines.map(
                        parser::parse,
                    ),
                )
            c.repository.saveToLibrary(s.recipe.id, null)
            c.planner.addToList(cake)
            c.repository.tick(c.repository.snapshot().liveItems.first().id)
        }
        return c
    }

    private fun rows(c: AppContainer): List<MealLogEntity> = runBlocking { c.db.dao().allMealLog() }

    private fun live(c: AppContainer) = rows(c).filter { it.deletedAt == null }.mapNotNull(MealLog::read)

    private fun frozen(c: AppContainer) = runBlocking { c.repository.observeFreezer().first() }

    /** The list's own tables, how far its revs have got, the week's plan, and what is marked ready or cooked. */
    private fun everythingElse(c: AppContainer): String =
        runBlocking {
            val l = c.repository.snapshot()
            val week = c.planner.week(c.planner.currentWeek())
            val notes = c.db.dao().recipeNotes().map { it.copy(updatedAt = 0) }
            listOf(l.listRev, l.items.values.toList(), l.contributions, l.ticks, l.uses, week, notes).toString()
        }

    private fun portionsMade(
        c: AppContainer,
        n: String,
    ) = runBlocking {
        val s = c.repository.nutritionSource(cake)!!
        val recipe = NutritionCalculator().estimate(s.lines, s.locale, s.servings, s.edits).recipe
        assertTrue(c.repository.setNutritionEdits(cake, NutritionEdits(portions = PortionsEdit(recipe, n))))
    }

    /**
     * Until the database says [done]. The screen is let settle first each time: an Undo is run from the main thread,
     * which only turns while the test looks at the screen.
     */
    private fun waitFor(done: () -> Boolean) =
        compose.waitUntil(10_000) {
            compose.waitForIdle()
            done()
        }

    private fun wait(tag: String) =
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    private fun waitGone(tag: String) =
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isEmpty() }

    private fun waitText(
        text: String,
        substring: Boolean = false,
    ) = compose.waitUntil(10_000) {
        compose.onAllNodes(hasText(text, substring = substring), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun launch(c: AppContainer) =
        compose.setContent {
            HyperShopTheme(dynamicColor = false) { HyperShopApp(c, rememberNavController()) }
        }

    private fun toRecipes() {
        wait("tab-${Routes.RECIPES}")
        compose.onNode(hasTestTag("tab-${Routes.RECIPES}"), useUnmergedTree = true).performClick()
        wait("lib-$cake")
    }

    private fun openCake() {
        compose.onNodeWithTag("lib-$cake").performClick()
        wait("recipe-detail")
    }

    /** "Log meal" on the open recipe's page, and its review once it has read what it would log. */
    private fun openReviewFromRecipe() {
        compose.waitUntil(
            10_000,
        ) { runCatching { compose.onNodeWithTag("recipe-detail").performScrollToNode(hasTestTag("log-meal")) }.isSuccess }
        compose.onNodeWithTag("log-meal").performClick()
        wait("log-meal-form")
        wait("log-figures")
    }

    @Test
    fun aMealLoggedFromARecipeIsInTheLogAndIsChangedDeletedAndBroughtBack() {
        val c = saved()
        val before = everythingElse(c)
        // Started afresh by bumping [run]: a new back stack and new view models over the same database.
        var run by mutableIntStateOf(0)
        compose.setContent {
            key(run) {
                val owner =
                    remember {
                        object : ViewModelStoreOwner {
                            override val viewModelStore = ViewModelStore()
                        }
                    }
                CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                    HyperShopTheme(dynamicColor = false) { HyperShopApp(c, rememberNavController()) }
                }
            }
        }
        toRecipes()
        openCake()
        openReviewFromRecipe()
        compose.onNodeWithTag("log-name").assertTextEquals("Cake")
        compose.onNodeWithTag("log-day").assertTextContains("Today")
        compose.onNodeWithTag("log-time").assertTextContains("13:05")
        compose.onNodeWithTag("log-figures").assertTextContains("1 portion · About ", substring = true)
        compose.onNodeWithTag("eaten-1.5").performClick()
        compose.onRoot().captureRoboImage(Shots.path("log-meal-recipe-light.png"))
        // Nothing is written by looking.
        assertEquals(emptyList<MealLogEntity>(), rows(c))
        // Tapped twice before the screen has drawn again.
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("log-confirm").performClick()
        runCatching { compose.onNodeWithTag("log-confirm").performClick() }
        compose.mainClock.autoAdvance = true
        waitText("Logged 1½ portions of Cake")
        waitFor { rows(c).isNotEmpty() }
        val meal = live(c).single()
        assertEquals(1, rows(c).size)
        assertEquals(MealKind.RECIPE, meal.kind)
        assertEquals(Exact.of(3, 2), meal.portions)
        assertEquals(today, meal.at.date)
        assertEquals(13 * 60 + 5, meal.at.minute)
        assertEquals("Europe/London", meal.at.zone)
        assertEquals(FigureSource.RECIPE, meal.snapshot.source)
        assertEquals("4", meal.snapshot.portionsMade)
        // Back on the recipe's page; and out of it, to the log.
        compose.onNodeWithTag("recipe-detail").assertExists()
        Espresso.pressBack()
        waitGone("recipe-detail")
        compose.onNodeWithTag("meals").performClick()
        wait("meal-log")
        wait("meal-${meal.id}")
        compose.onNodeWithText("Logged · 1 meal").assertExists()
        compose.onNodeWithText(MealLogText.line(meal)).assertExists()
        compose.onRoot().captureRoboImage(Shots.path("meal-log-journey-light.png"))
        // Changed: two portions of the same figures.
        compose.onNodeWithTag("meal-${meal.id}").performClick()
        compose.onNodeWithTag("eaten-2").performClick()
        compose.onNodeWithTag("meal-save").performClick()
        waitText("2 portions · About ", substring = true)
        val two = live(c).single()
        assertEquals(meal.snapshot, two.snapshot)
        assertEquals(meal.version + 1, two.version)
        // Deleted, and brought back.
        compose.onNodeWithTag("meal-${meal.id}").performClick()
        compose.onNodeWithTag("meal-delete").performScrollTo().performClick()
        wait("nothing-logged")
        assertEquals(emptyList<Any>(), live(c))
        waitText("Undo")
        compose.onNodeWithText("Undo").performClick()
        wait("meal-${meal.id}")
        assertEquals(two.copy(version = two.version + 2), live(c).single())
        // Something that is no recipe, with only what is known of it.
        compose.onNodeWithTag("meals-add").performClick()
        wait("meal-picker")
        compose.onNodeWithTag("pick-other").performClick()
        wait("log-meal-form")
        compose.onNodeWithTag("log-other-name").performTextInput("Flapjack")
        compose.onNodeWithTag("log-typed-ENERGY").performScrollTo().performTextInput("250")
        compose.onNodeWithTag("log-confirm").performClick()
        waitText("Logged · 2 meals")
        compose.onNodeWithTag("logged-Protein").assertTextContains("partial", substring = true)
        // This week's meal again, eaten yesterday: the same recipe twice is two meals, each on its own day.
        compose.onNodeWithTag("meals-add").performClick()
        wait("meal-picker")
        compose.onNodeWithTag("pick-week-0").assertTextContains("Cake").performClick()
        wait("log-figures")
        compose.onNodeWithTag("log-day").performClick()
        compose.onNodeWithText("Wednesday, January 13, 2027", substring = true).performClick()
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithTag("log-day").assertTextContains("Yesterday")
        compose.onNodeWithTag("log-confirm").performClick()
        waitFor { live(c).size == 3 }
        compose.onNodeWithText("Logged · 2 meals").assertExists()
        compose.onNodeWithTag("day-back").performClick()
        waitText("Yesterday · Wed 13 Jan")
        waitText("Logged · 1 meal")
        assertEquals(listOf(today.minusDays(1), today, today), live(c).map { it.at.date })
        // None of it moved the shopping list, a tick, a rev, the plan, or what is ready or cooked.
        assertEquals(before, everythingElse(c))
        assertEquals(emptyList<Any>(), frozen(c))
        // The app started again: the log is what it was, and nothing is logged by starting.
        val kept = rows(c)
        run++
        toRecipes()
        compose.onNodeWithTag("meals").performClick()
        wait("meal-${meal.id}")
        compose.onNodeWithText("Logged · 2 meals").assertExists()
        assertEquals(kept, rows(c))
    }

    @Test
    fun aReviewLeftOpenAcrossARestartStillLogsOnce() {
        val c = saved()
        val restart = StateRestorationTester(compose)
        restart.setContent { HyperShopTheme(dynamicColor = false) { HyperShopApp(c, rememberNavController()) } }
        toRecipes()
        openCake()
        openReviewFromRecipe()
        compose.onNodeWithTag("eaten-other").performClick()
        compose.onNodeWithTag("eaten-field").performTextReplacement("1/3")
        compose.onNodeWithTag("log-figures").assertTextContains("1/3 portion", substring = true)
        // The screen is torn down and made again from what it saved, as after the app was closed behind it.
        restart.emulateSavedInstanceStateRestore()
        wait("log-meal-form")
        wait("log-figures")
        compose.onNodeWithTag("log-figures").assertTextContains("1/3 portion", substring = true)
        assertEquals(emptyList<MealLogEntity>(), rows(c))
        compose.onNodeWithTag("log-confirm").performClick()
        waitFor { rows(c).isNotEmpty() }
        waitText("Logged 1/3 portion of Cake")
        assertEquals(Exact.of(1, 3), live(c).single().portions)
        assertEquals(1, rows(c).size)
    }

    @Test
    fun aRecipeChangedBehindAnOpenReviewIsNotLoggedAsItWas() {
        val c = saved()
        launch(c)
        toRecipes()
        openCake()
        openReviewFromRecipe()
        // Another screen says it makes eight portions, while this review still shows a quarter of it.
        portionsMade(c, "8")
        compose.onNodeWithTag("log-confirm").performClick()
        waitText(MealLogText.CHANGED)
        assertEquals(emptyList<MealLogEntity>(), rows(c))
        // Looked at again it is an eighth, and is logged as that.
        openReviewFromRecipe()
        compose.onNodeWithTag("log-confirm").performClick()
        waitFor { rows(c).isNotEmpty() }
        assertEquals("8", live(c).single().snapshot.portionsMade)
    }

    @Test
    fun theCookingViewLogsAMealOnlyWhenAsked() {
        val c = saved()
        runBlocking { c.repository.markReady(cake) }
        launch(c)
        toRecipes()
        openCake()
        compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithTag("recipe-detail").performScrollToNode(hasTestTag("cook-recipe")) }.isSuccess
        }
        compose.onNodeWithTag("cook-recipe").performClick()
        wait("cooking-view")
        // Cooked, and some of it frozen: neither is eating it.
        compose.waitUntil(10_000) { scrollCooking("cooking-cooked") }
        compose.onNodeWithTag("cooking-cooked").performClick()
        scrollCooking("cooking-freeze")
        compose.onNodeWithTag("cooking-freeze").performClick()
        compose.onNodeWithTag("freezer-save").performClick()
        waitFor { frozen(c).isNotEmpty() }
        assertEquals(emptyList<MealLogEntity>(), rows(c))
        // Asked for, it is one meal, by the recipe as it stands.
        scrollCooking("cooking-log")
        compose.onNodeWithTag("cooking-log").performClick()
        wait("log-figures")
        compose.onNodeWithTag("log-confirm").performClick()
        waitFor { rows(c).isNotEmpty() }
        assertEquals(MealKind.RECIPE, live(c).single().kind)
        // The freezer is what it was after freezing: eating a fresh portion takes nothing out.
        assertEquals(1, frozen(c).size)
        assertNotNull(runBlocking { c.db.dao().recipeNote(cake) }!!.lastCookedAt)
    }

    /** The cooking view's own list is the only scrolling thing in it. */
    private fun scrollCooking(tag: String): Boolean =
        runCatching {
            compose.onNode(
                androidx.compose.ui.test.hasScrollToNodeAction() and androidx.compose.ui.test.hasAnyAncestor(hasTestTag("cooking-view")),
            )
                .performScrollToNode(hasTestTag(tag))
        }.isSuccess

    @Test
    fun aFrozenPortionIsLoggedFromItsBatchAndLeavesTheFreezerOnlyWhenTicked() {
        val c = saved()
        val (batch, old) =
            runBlocking {
                val b = c.repository.putInFreezer("Cake", 3, today.minusDays(40), cake)!!
                // As everything frozen before this version is: no figures of its own.
                val o = c.db.dao().putFreezerEntry(FreezerEntryEntity(0, cake, "Cake", 2, today.minusDays(90).toEpochDay()))
                b to o
            }
        val before = everythingElse(c)
        // Since it was frozen the recipe has been said to make eight: the batch is still the four it was made as.
        portionsMade(c, "8")
        val afterCorrection = everythingElse(c)
        launch(c)
        toRecipes()
        compose.onNodeWithTag("freezer").performClick()
        wait("freezer-list")
        wait("log-$batch")
        compose.onRoot().captureRoboImage(Shots.path("freezer-log-meal-light.png"))
        compose.onNodeWithTag("log-$batch").performClick()
        wait("log-figures")
        compose.onNodeWithTag("log-recipe-now").assertDoesNotExist()
        compose.onNodeWithTag("log-take-out").assertIsOff()
        compose.onNodeWithTag("log-confirm").performClick()
        waitFor { live(c).size == 1 }
        val first = live(c).single()
        assertEquals(MealKind.FROZEN, first.kind)
        assertEquals(FigureSource.BATCH, first.snapshot.source)
        assertEquals("4", first.snapshot.portionsMade)
        // Not ticked: three are still there.
        assertEquals(listOf(2, 3), frozen(c).map { it.portions })
        // Ticked: the meal and the portion go together, and Undo brings both back.
        compose.onNodeWithTag("log-$batch").performClick()
        wait("log-figures")
        compose.onNodeWithTag("log-take-out").performClick()
        compose.onNodeWithTag("log-confirm").performClick()
        waitText("Logged 1 portion of Cake · 1 out of the freezer")
        waitFor { live(c).size == 2 }
        assertEquals(listOf(2, 2), frozen(c).map { it.portions })
        // The message before it has gone: its Undo, fading out, is not the one to tap.
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Logged 1 portion of Cake")).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Undo").performClick()
        waitFor { live(c).size == 1 && frozen(c).map { it.portions } == listOf(2, 3) }
        // The stepper takes a portion out and logs nothing.
        compose.onNodeWithTag("portions-$batch-fewer").performClick()
        waitFor { frozen(c).map { it.portions } == listOf(2, 2) }
        assertEquals(1, live(c).size)
        // What was frozen before figures were kept: not known, unless told to go by the recipe as saved today.
        compose.onNodeWithTag("log-$old").performClick()
        wait("log-figures")
        compose.onNodeWithTag("log-figures").assertTextEquals("1 portion · Nutrition not known: frozen before figures were kept")
        compose.onNodeWithTag("log-recipe-now").assertIsOff()
        compose.onNodeWithTag("log-confirm").performClick()
        waitFor { live(c).size == 2 }
        val unknown = live(c).first { it.id != first.id }
        assertEquals(FigureSource.NONE, unknown.snapshot.source)
        assertEquals(null, unknown.snapshot[Nutrient.ENERGY].value)
        compose.onNodeWithTag("log-$old").performClick()
        wait("log-figures")
        compose.onNodeWithTag("log-recipe-now").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag("log-figures") and hasText("About", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("log-confirm").performClick()
        waitFor { live(c).size == 3 }
        val chosen = live(c).first { it.id != first.id && it.id != unknown.id }
        assertEquals(MealKind.FROZEN, chosen.kind)
        // Said to be the recipe's of today (an eighth), never the batch's.
        assertEquals(FigureSource.RECIPE, chosen.snapshot.source)
        assertEquals("8", chosen.snapshot.portionsMade)
        // The list, the plan and the notes are as the correction left them; logging moved none of them.
        assertEquals(afterCorrection, everythingElse(c))
        assertTrue(before != afterCorrection)
    }
}
