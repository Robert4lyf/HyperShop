package com.robert4lyf.hypershop.ui.meals

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.compose.rememberNavController
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.robert4lyf.hypershop.core.model.ParsedBy
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.nutrition.CookedBatch
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.NewBatch
import com.robert4lyf.hypershop.core.nutrition.NutritionCalculator
import com.robert4lyf.hypershop.core.nutrition.NutritionEdits
import com.robert4lyf.hypershop.core.nutrition.PortionsEdit
import com.robert4lyf.hypershop.core.parse.RuleParser
import com.robert4lyf.hypershop.data.CookedBatchEntity
import com.robert4lyf.hypershop.data.LogRequest
import com.robert4lyf.hypershop.data.MealLog
import com.robert4lyf.hypershop.data.MealSource
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.testutil.Shots
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.testutil.ticking
import com.robert4lyf.hypershop.ui.HyperShopApp
import com.robert4lyf.hypershop.ui.Routes
import com.robert4lyf.hypershop.ui.theme.HyperShopTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneId

/**
 * Stage 4F the way it is used: the app itself, from its first screen. A recipe that serves four, logged from its own page
 * until there is none left; the fifth not to be had; another batch only when asked for. The recipe is made up.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
class CookedBatchJourneyTest {
    @get:Rule val compose = createComposeRule()

    private val cake = "https://example.com/cake"
    private val today = LocalDate.of(2027, 1, 14)
    private var run by mutableIntStateOf(0)

    private fun saved(servings: Int? = 4): AppContainer {
        val now = today.atTime(13, 5).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val c = TestContainer.create(clock = ticking(now))
        runBlocking {
            c.awaitReady()
            val parser = RuleParser(c.catalog)
            val lines = listOf("400g plain flour", "100g butter", "200g caster sugar").map(parser::parse)
            val s = c.repository.storeRecipe(cake, "Cake", servings, UnitLocale.METRIC, "WEB", ParsedBy.RULES, null, false, lines)
            c.repository.saveToLibrary(s.recipe.id, null)
        }
        return c
    }

    private fun live(c: AppContainer) = runBlocking { c.db.dao().allMealLog() }.filter { it.deletedAt == null }.mapNotNull(MealLog::read)

    private fun batch(c: AppContainer): CookedBatch? = runBlocking { c.batches.current(cake) }

    private fun batches(c: AppContainer): List<CookedBatchEntity> = runBlocking { c.db.dao().cookedBatches() }

    private fun begun(
        c: AppContainer,
        made: Long = 4,
        left: Long = made,
    ) = runBlocking { c.batches.start(cake, c.batches.current(cake), NewBatch(Exact.of(made), Exact.of(left))) }!!

    private fun wait(tag: String) =
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    private fun waitGone(tag: String) =
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isEmpty() }

    private fun waitText(text: String) =
        compose.waitUntil(10_000) { compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    private fun waitFor(done: () -> Boolean) =
        compose.waitUntil(10_000) {
            compose.waitForIdle()
            done()
        }

    /** The app, started again by bumping [run]: a new back stack and new view models over the same database. */
    private fun launch(c: AppContainer) =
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

    /** The dialog as it stands once its last change is drawn: taken at once, the picture is of the frame before. */
    private fun shootDialog(name: String) {
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        org.robolectric.shadows.ShadowLooper.idleMainLooper(500, java.util.concurrent.TimeUnit.MILLISECONDS)
        compose.onNode(isDialog()).captureRoboImage(Shots.path(name))
    }

    private fun toRecipes() {
        wait("tab-${Routes.RECIPES}")
        compose.onNode(hasTestTag("tab-${Routes.RECIPES}"), useUnmergedTree = true).performClick()
        wait("lib-$cake")
    }

    private fun openCake() {
        toRecipes()
        compose.onNodeWithTag("lib-$cake").performClick()
        wait("recipe-detail")
    }

    private fun scrollPage(tag: String) =
        compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithTag("recipe-detail").performScrollToNode(hasTestTag(tag)) }.isSuccess
        }

    /** "Log meal" on the open recipe's page, and its review once it has read what there is and shows [tag]. */
    private fun reviewOf(tag: String) {
        scrollPage("log-meal")
        compose.onNodeWithTag("log-meal").performClick()
        wait(tag)
    }

    private fun confirm(
        c: AppContainer,
        meals: Int,
    ) {
        compose.onNodeWithTag("log-confirm").assertIsEnabled().performClick()
        waitFor { live(c).size == meals }
        waitGone("log-meal-form")
    }

    /** What the owner did: "Log meal" on the saved recipe's page, again and again, of a recipe that serves four. */
    @Test
    fun aRecipeThatServesFourIsNotEatenFiveTimes() {
        val c = saved()
        launch(c)
        openCake()
        repeat(5) { n ->
            scrollPage("log-meal")
            compose.onNodeWithTag("log-meal").performClick()
            wait("log-confirm")
            compose.waitForIdle()
            runCatching { compose.onNodeWithTag("log-confirm").performClick() }
            waitFor { live(c).size >= minOf(n + 1, 4) }
        }
        compose.waitForIdle()
        Thread.sleep(500)
        compose.waitForIdle()
        assertEquals("portions logged of a batch of four", 4, live(c).size)
    }

    @Test
    fun fourThreeTwoOneNoneAndAnotherOnlyWhenAsked() {
        val c = saved()
        launch(c)
        openCake()
        // Looked at, there is no batch; nor is one made by opening the review and closing it.
        compose.onNodeWithTag("batch-left").assertDoesNotExist()
        reviewOf("batch-made")
        compose.onNodeWithTag("batch-made").assertTextContains("4")
        compose.onNodeWithTag("batch-left-now").assertDoesNotExist()
        shootDialog("log-meal-first-of-batch-light.png")
        compose.onNodeWithTag("log-cancel").performClick()
        waitGone("log-meal-form")
        assertEquals(emptyList<CookedBatchEntity>(), batches(c))
        // The first says what was made; after that there is nothing to say but how much.
        reviewOf("batch-made")
        confirm(c, 1)
        for (left in 3 downTo 1) {
            scrollPage("batch-left")
            waitText("$left of 4 left")
            if (left == 3) compose.onRoot().captureRoboImage(Shots.path("recipe-batch-left-light.png"))
            // Closed and opened again in between: it is what it was.
            if (left == 2) {
                run++
                openCake()
            }
            reviewOf("batch-this")
            compose.onNodeWithTag("batch-this").assertTextContains("$left of 4 left").assertIsSelected()
            compose.onNodeWithTag("batch-made").assertDoesNotExist()
            if (left == 1) compose.onNodeWithTag("eaten-1.5").assertIsNotEnabled()
            confirm(c, 5 - left)
        }
        // None left: nothing to choose, and nothing to log, until another batch is asked for.
        scrollPage("batch-left")
        waitText("0 of 4 left")
        reviewOf("batch-this")
        for (tag in listOf("batch-this", "eaten-0.5", "eaten-1", "eaten-1.5", "eaten-2", "eaten-other", "log-confirm")) {
            compose.onNodeWithTag(tag).assertIsNotEnabled()
        }
        shootDialog("log-meal-none-left-light.png")
        compose.onNodeWithTag("batch-new").performClick()
        wait("batch-made")
        compose.onNodeWithTag("log-confirm").assertIsEnabled()
        // Asked for and not logged, it is not begun.
        compose.onNodeWithTag("log-cancel").performClick()
        waitGone("log-meal-form")
        assertEquals(1, batches(c).size)
        reviewOf("batch-new")
        compose.onNodeWithTag("log-confirm").assertIsNotEnabled()
        compose.onNodeWithTag("batch-new").performClick()
        wait("batch-made")
        compose.onNodeWithTag("batch-made").performTextReplacement("6")
        confirm(c, 5)
        scrollPage("batch-left")
        waitText("5 of 6 left")
        assertEquals(listOf("4", "6"), batches(c).map { it.made })
        assertEquals(4, live(c).count { it.batchId == batches(c).first().id })
    }

    @Test
    fun partOfAPortionLeftIsAllThereIsToHave() {
        val c = saved()
        val b = begun(c)
        runBlocking { c.batches.setLeft(b, Exact.of(7, 4)) }
        launch(c)
        openCake()
        reviewOf("batch-this")
        compose.onNodeWithTag("batch-this").assertTextContains("1.75 of 4 left")
        // One and three quarters: a chip of its own, and two is not to be had.
        compose.onNodeWithTag("eaten-1.75").assertIsEnabled()
        compose.onNodeWithTag("eaten-2").assertIsNotEnabled()
        compose.onNodeWithTag("eaten-other").performClick()
        compose.onNodeWithTag("eaten-field").assertTextContains("1")
        for (bad in listOf("2", "1.76", "20", "0", "")) {
            compose.onNodeWithTag("eaten-field").performTextReplacement(bad)
            compose.onNodeWithTag("log-confirm").assertIsNotEnabled()
        }
        compose.onNodeWithText("1.25, 3/4 or 1 1/2. Up to 1.75.").assertExists()
        compose.onNodeWithTag("eaten-field").performTextReplacement("1.5")
        confirm(c, 1)
        // A quarter left, and it is what stands chosen: one is more than there is.
        scrollPage("batch-left")
        waitText("0.25 of 4 left")
        reviewOf("batch-this")
        compose.onNodeWithTag("eaten-0.25").assertIsSelected()
        compose.onNodeWithTag("eaten-0.5").assertIsNotEnabled()
        confirm(c, 2)
        assertEquals(Exact.of(1, 4), live(c).last().portions)
        assertEquals(Exact.ZERO, batch(c)!!.left)
    }

    @Test
    fun theMealLogsOwnWaysInAreHeldToTheSameBatch() {
        val c = saved()
        runBlocking { c.planner.addToList(cake) }
        begun(c, left = 2)
        launch(c)
        toRecipes()
        compose.onNodeWithTag("meals").performClick()
        wait("meals-add")
        // This week's meal is that recipe, and that batch.
        compose.onNodeWithTag("meals-add").performClick()
        wait("pick-week-0")
        compose.onNodeWithTag("pick-week-0").assertTextContains("2 of 4 left").performClick()
        wait("batch-this")
        confirm(c, 1)
        // So is the same recipe by its name.
        compose.onNodeWithTag("meals-add").performClick()
        wait("meal-picker")
        compose.onNodeWithTag("meal-picker").performScrollToNode(hasTestTag("pick-saved-0"))
        compose.onNodeWithTag("pick-saved-0").assertTextContains("1 of 4 left").performClick()
        wait("batch-this")
        confirm(c, 2)
        compose.onNodeWithTag("meals-add").performClick()
        wait("pick-week-0")
        compose.onNodeWithTag("pick-week-0").assertTextContains("0 of 4 left").performClick()
        wait("batch-this")
        compose.onNodeWithTag("log-confirm").assertIsNotEnabled()
        compose.onNodeWithTag("log-cancel").performClick()
        // One of them opened: it can be less, and not more than it was.
        val meal = live(c).first()
        wait("meal-${meal.id}")
        compose.onNodeWithTag("meal-${meal.id}").performClick()
        wait("edit-meal-form")
        compose.onNodeWithTag("eaten-1.5").assertIsNotEnabled()
        compose.onNodeWithTag("eaten-0.5").performClick()
        compose.onNodeWithTag("meal-save").performClick()
        waitFor { batch(c)!!.left == Exact.of(1, 2) }
        // Deleted, its half is left too; eaten behind the message, the Undo says why it did nothing.
        wait("meal-${meal.id}")
        compose.onNodeWithTag("meal-${meal.id}").performClick()
        wait("edit-meal-form")
        compose.onNodeWithTag("meal-delete").performScrollTo().performClick()
        waitFor { batch(c)!!.left == Exact.ONE }
        runBlocking {
            val source = MealSource.Recipe(cake)
            c.meals.log(LogRequest("behind-0001", source, c.now(), Exact.ONE, c.meals.preview(source)!!))
        }
        waitText("Undo")
        compose.onNodeWithText("Undo").performClick()
        waitText("Not undone: not enough left in that batch")
        assertEquals(Exact.ZERO, batch(c)!!.left)
        assertEquals(1, batches(c).size)
    }

    @Test
    fun howMuchIsLeftIsPutRightOnTheRecipesPageAndUndone() {
        val c = saved()
        begun(c)
        launch(c)
        openCake()
        scrollPage("batch-left")
        compose.onNodeWithTag("batch-left").assertTextContains("4 of 4 left").assertHeightIsAtLeast(48.dp).performClick()
        wait("batch-form")
        compose.onNodeWithTag("batch-save").assertIsNotEnabled()
        for (bad in listOf("5", "", "x")) {
            compose.onNodeWithTag("batch-left-field").performTextReplacement(bad)
            compose.onNodeWithTag("batch-save").assertIsNotEnabled()
        }
        compose.onNodeWithTag("batch-left-field").performTextReplacement("2 1/2")
        shootDialog("recipe-batch-correct-light.png")
        compose.onNodeWithTag("batch-save").performClick()
        waitText("2\u00bd of 4 left")
        assertEquals(Exact.of(5, 2), batch(c)!!.left)
        // None of it was eaten.
        assertEquals(emptyList<Any>(), live(c))
        // Another begun from the same place, without a meal.
        compose.onNodeWithTag("batch-left").performClick()
        wait("batch-form")
        compose.onNodeWithTag("batch-new").performClick()
        wait("batch-made")
        compose.onNodeWithTag("batch-made").assertTextContains("4")
        compose.onNodeWithTag("batch-save").assertIsEnabled().performClick()
        waitText("4 of 4 left")
        assertEquals(2, batches(c).size)
        assertEquals(emptyList<Any>(), live(c))
    }

    @Test
    fun whatItMadeIsAskedWhenTheRecipeDoesNotSay() {
        val c = saved(servings = null)
        launch(c)
        openCake()
        reviewOf("batch-made")
        // Not guessed: nothing stands in the field, and nothing can be logged till something does.
        compose.onNodeWithTag("log-confirm").assertIsNotEnabled()
        for (bad in listOf("0", "100", "lots")) {
            compose.onNodeWithTag("batch-made").performTextReplacement(bad)
            compose.onNodeWithTag("log-confirm").assertIsNotEnabled()
        }
        compose.onNodeWithTag("batch-made").performTextReplacement("1 1/2")
        compose.onNodeWithTag("eaten-2").assertIsNotEnabled()
        confirm(c, 1)
        scrollPage("batch-left")
        waitText("\u00bd of 1\u00bd left")
    }

    @Test
    fun cookedForMoreItOffersThatManyAndIsTheSameBatchOnTheRecipesPage() {
        val c = saved()
        launch(c)
        openCake()
        scrollPage("cook-recipe")
        compose.onNodeWithTag("cook-recipe").performClick()
        wait("cooking-view")
        repeat(2) { compose.onNodeWithTag("cooking-for-more").performClick() }
        compose.waitUntil(10_000) {
            runCatching {
                compose.onNode(hasScrollToNodeAction() and hasAnyAncestor(hasTestTag("cooking-view")))
                    .performScrollToNode(hasTestTag("cooking-log"))
            }.isSuccess
        }
        compose.onNodeWithTag("cooking-log").performClick()
        wait("batch-made")
        compose.onNodeWithTag("batch-made").assertTextContains("6")
        confirm(c, 1)
        // Back at four, it is still that batch.
        repeat(2) { compose.onNodeWithTag("cooking-for-fewer").performClick() }
        compose.onNodeWithTag("cooking-log").performClick()
        wait("batch-this")
        compose.onNodeWithTag("batch-this").assertTextContains("5 of 6 left")
        compose.onNodeWithTag("log-cancel").performClick()
        waitGone("log-meal-form")
        compose.onNodeWithText("Back to recipe").performClick()
        waitGone("cooking-view")
        scrollPage("batch-left")
        waitText("5 of 6 left")
    }

    @Test
    fun aRecipeCorrectedSinceIsOnlyGoneByWhenTicked() {
        val c = saved()
        runBlocking {
            val source = MealSource.Recipe(cake, NewBatch(Exact.of(4)))
            c.meals.log(LogRequest("first-0001", source, c.now(), Exact.ONE, c.meals.preview(source)!!))
            val of = c.repository.nutritionSource(cake)!!
            val recipe = NutritionCalculator().estimate(of.lines, of.locale, of.servings, of.edits).recipe
            assertTrue(c.repository.setNutritionEdits(cake, NutritionEdits(portions = PortionsEdit(recipe, "8"))))
        }
        val was = live(c).single().snapshot
        launch(c)
        openCake()
        reviewOf("log-recipe-now")
        compose.onNodeWithTag("batch-this").assertTextContains("3 of 4 left")
        confirm(c, 2)
        assertTrue(live(c).all { it.snapshot.same(was) })
        reviewOf("log-recipe-now")
        compose.onNodeWithTag("log-recipe-now").performScrollTo().performClick()
        confirm(c, 3)
        // Half as much in a portion, and still one of the four.
        assertEquals(1, live(c).count { !it.snapshot.same(was) })
        assertEquals(Exact.ONE, batch(c)!!.left)
    }

    @Test
    fun aNewBatchBeingSaidOutlivesARestartAndIsBegunOnce() {
        val c = saved()
        begun(c, left = 1)
        val restart = StateRestorationTester(compose)
        restart.setContent { HyperShopTheme(dynamicColor = false) { HyperShopApp(c, rememberNavController()) } }
        openCake()
        reviewOf("batch-this")
        compose.onNodeWithTag("batch-new").performClick()
        wait("batch-made")
        compose.onNodeWithTag("batch-made").performTextReplacement("3")
        compose.onNodeWithTag("eaten-2").performClick()
        restart.emulateSavedInstanceStateRestore()
        wait("batch-made")
        compose.onNodeWithTag("batch-new").assertIsSelected()
        compose.onNodeWithTag("batch-made").assertTextContains("3")
        compose.onNodeWithTag("eaten-2").assertIsSelected()
        assertEquals(1, batches(c).size)
        // Tapped twice before the screen has drawn again.
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("log-confirm").performClick()
        runCatching { compose.onNodeWithTag("log-confirm").performClick() }
        compose.mainClock.autoAdvance = true
        waitFor { live(c).isNotEmpty() }
        compose.waitForIdle()
        assertEquals(1, live(c).size)
        assertEquals(listOf("4", "3"), batches(c).map { it.made })
        assertEquals(Exact.ONE, batch(c)!!.left)
    }

    @Test
    fun aBatchThatRanOutBehindAnOpenReviewIsNotLogged() {
        val c = saved()
        val b = begun(c, left = 1)
        launch(c)
        openCake()
        reviewOf("batch-this")
        compose.onNodeWithTag("log-confirm").assertIsEnabled()
        runBlocking { c.batches.setLeft(b, Exact.ZERO) }
        compose.onNodeWithTag("log-confirm").performClick()
        waitText(MealLogText.CHANGED)
        assertEquals(emptyList<Any>(), live(c))
        reviewOf("batch-this")
        compose.onNodeWithTag("batch-this").assertTextContains("0 of 4 left")
        compose.onNodeWithTag("log-confirm").assertIsNotEnabled()
    }

    @Test
    fun whatIsFrozenFromTheBatchLeavesItUnlessTheTickIsTakenOff() {
        val c = saved()
        begun(c, left = 3)
        launch(c)
        openCake()
        scrollPage("freeze-recipe")
        compose.onNodeWithTag("freeze-recipe").performClick()
        wait("freezer-from-batch")
        // All that is left of it, and no more, out of the batch.
        compose.onNodeWithTag("freezer-from-batch").assertIsOn().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("3 portions").assertExists()
        compose.onNodeWithTag("freezer-portions-more").assertIsNotEnabled()
        compose.onNodeWithTag("freezer-portions-fewer").performClick()
        shootDialog("freeze-from-batch-light.png")
        compose.onNodeWithTag("freezer-save").performClick()
        waitFor { batch(c)!!.left == Exact.ONE }
        assertEquals(2, runBlocking { c.db.dao().freezer() }.single().portions)
        scrollPage("batch-left")
        waitText("1 of 4 left")
        assertEquals(emptyList<Any>(), live(c))
        // Back to the list, where the message is: Undo puts them back in the batch.
        Espresso.pressBack()
        waitGone("recipe-detail")
        waitText("Undo")
        compose.onNodeWithText("Undo").performClick()
        waitFor { batch(c)!!.left == Exact.of(3) }
        assertTrue(runBlocking { c.db.dao().freezer() }.isEmpty())
        // By name on the freezer's own page it is the same batch; the tick off, the freezer is as it always was.
        compose.onNodeWithTag("freezer").performClick()
        wait("freezer-add")
        compose.onNodeWithTag("freezer-add").performClick()
        wait("freezer-name")
        compose.onNodeWithTag("freezer-from-batch").assertDoesNotExist()
        compose.onNodeWithTag("freezer-name").performTextInput("cake")
        wait("freezer-from-batch")
        compose.onNodeWithTag("freezer-from-batch").assertIsOn().performClick()
        repeat(4) { compose.onNodeWithTag("freezer-portions-more").performClick() }
        compose.onNodeWithTag("freezer-save").performClick()
        waitFor { runBlocking { c.db.dao().freezer() }.isNotEmpty() }
        assertEquals(5, runBlocking { c.db.dao().freezer() }.single().portions)
        assertEquals(Exact.of(3), batch(c)!!.left)
    }

    @Test
    fun undoOfFreezingSaysWhyWhenThePortionsAreNotThereToGoBack() {
        val c = saved()
        begun(c)
        launch(c)
        openCake()
        scrollPage("freeze-recipe")
        compose.onNodeWithTag("freeze-recipe").performClick()
        wait("freezer-from-batch")
        compose.onNodeWithTag("freezer-save").performClick()
        waitFor { batch(c)!!.left == Exact.ZERO }
        // One taken out of the freezer behind the message.
        val line = runBlocking { c.db.dao().freezer() }.single()
        runBlocking { c.repository.setPortions(line.id, 3) }
        Espresso.pressBack()
        waitGone("recipe-detail")
        waitText("Undo")
        compose.onNodeWithText("Undo").performClick()
        waitText("Not undone: that freezer line has changed")
        assertEquals(Exact.ZERO, batch(c)!!.left)
        assertEquals(3, runBlocking { c.db.dao().freezer() }.single().portions)
    }

    @Test
    fun whatWasLoggedBeforeBatchesIsLeftAloneAndHowMuchIsLeftIsAsked() {
        val c = saved()
        runBlocking {
            // Five of a recipe that serves four, as the last version let them be.
            val snapshot = c.meals.preview(MealSource.Recipe(cake))!!.snapshot.encode()
            for (i in 1..5) {
                c.db.dao().insertMealLog(
                    com.robert4lyf.hypershop.data.MealLogEntity(
                        "old-meal-$i", "RECIPE", "Cake", today.toEpochDay() - i, 700, 0, "Europe/London", "1", snapshot, cake,
                        createdAt = i.toLong(), updatedAt = i.toLong(),
                    ),
                )
            }
        }
        val old = live(c)
        launch(c)
        openCake()
        compose.onNodeWithTag("batch-left").assertDoesNotExist()
        reviewOf("batch-left-now")
        compose.onNodeWithTag("batch-made").assertTextContains("4")
        compose.onNodeWithTag("batch-left-now").assertTextContains("4").performTextReplacement("2")
        confirm(c, 6)
        scrollPage("batch-left")
        waitText("1 of 4 left")
        assertEquals(old, live(c).filter { it.id.startsWith("old-") })
        assertTrue(old.all { it.batchId == null })
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h568dp-xhdpi", fontScale = 2f)
    fun onASmallScreenWithLargeTextEverythingAboutABatchCanBeReached() {
        val c = saved()
        runBlocking { c.repository.putInFreezer("Cake", 1, today, cake) }
        launch(c)
        openCake()
        reviewOf("batch-made")
        for (tag in listOf("log-day", "log-time", "batch-made", "batch-left-now", "eaten-0.5", "eaten-1", "eaten-2", "eaten-other")) {
            compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
        compose.onNodeWithTag("batch-made").performScrollTo()
        shootDialog("log-meal-batch-small-large-text.png")
        confirm(c, 1)
        scrollPage("batch-left")
        waitText("2 of 4 left")
        reviewOf("batch-this")
        for (tag in listOf("batch-this", "batch-new")) {
            compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
        compose.onNodeWithTag("log-confirm").assertIsDisplayed()
        compose.onNodeWithTag("log-cancel").performClick()
        waitGone("log-meal-form")
        scrollPage("batch-left")
        compose.onNodeWithTag("batch-left").assertIsDisplayed().performClick()
        wait("batch-form")
        for (tag in listOf("batch-this", "batch-new", "batch-left-field")) {
            compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
        compose.onNodeWithTag("batch-save").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("batch-cancel").performClick()
        waitGone("batch-form")
        assertNull(live(c).single().snapshot.unknown)
    }
}
