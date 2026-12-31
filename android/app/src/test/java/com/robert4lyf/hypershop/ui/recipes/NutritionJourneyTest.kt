package com.robert4lyf.hypershop.ui.recipes

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.robert4lyf.hypershop.core.model.ParsedBy
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.nutrition.LineEdit
import com.robert4lyf.hypershop.core.nutrition.Nutrient
import com.robert4lyf.hypershop.core.nutrition.NutritionCalculator
import com.robert4lyf.hypershop.core.nutrition.PortionsFrom
import com.robert4lyf.hypershop.core.parse.RuleParser
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.testutil.Shots
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.ui.HyperShopApp
import com.robert4lyf.hypershop.ui.Routes
import com.robert4lyf.hypershop.ui.theme.HyperShopTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Stage 4A, the way it is used: the app itself, the Recipes tab, a saved recipe's page, its nutrition card, the review,
 * a weight typed, the portions set. With no network (the container fetches nothing and has no key) and with the
 * recipe on the shopping list throughout, which must be exactly as it was at the end.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
class NutritionJourneyTest {
    @get:Rule val compose = createComposeRule()

    private val key = "https://example.com/chicken-and-rice"
    private val lines = listOf("500g chicken breast", "300g basmati rice", "2 tbsp olive oil", "400g tin chopped tomatoes", "2 potatoes")

    private fun saved(): AppContainer {
        val c = TestContainer.create()
        runBlocking {
            c.awaitReady()
            val parser = RuleParser(c.catalog)
            val s =
                c.repository.storeRecipe(
                    key, "Chicken and rice", 4, UnitLocale.METRIC, "WEB", ParsedBy.RULES, null, false, lines.map(parser::parse),
                )
            c.repository.saveToLibrary(s.recipe.id, null)
            // On the list too, with something of it bought.
            c.planner.addToList(key)
            c.repository.tick(c.repository.snapshot().liveItems.first().id)
        }
        return c
    }

    private fun wait(tag: String) =
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    private fun waitText(text: String) =
        compose.waitUntil(10_000) { compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    /** The list's own tables, and how far its revs have got. */
    private fun shopping(c: AppContainer): String =
        runBlocking {
            val l = c.repository.snapshot()
            val week = c.planner.week(c.planner.currentWeek())
            listOf(l.listRev, l.items.values.toList(), l.contributions, l.ticks, l.uses, week).toString()
        }

    @Test
    fun fromTheRecipesTabToACorrectedEstimateWithTheListUntouched() {
        val c = saved()
        val before = shopping(c)
        val saidBefore = runBlocking { c.repository.librarySource(c.repository.nutritionSource(key)!!.recipeId) }
        compose.setContent { HyperShopTheme(dynamicColor = false) { HyperShopApp(c, rememberNavController()) } }
        wait("tab-${Routes.RECIPES}")
        compose.onNode(hasTestTag("tab-${Routes.RECIPES}"), useUnmergedTree = true).performClick()
        wait("lib-$key")
        compose.onNodeWithTag("lib-$key").performClick()
        wait("recipe-detail")
        compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithTag("recipe-detail").performScrollToNode(hasTestTag("nutrition-card")) }.isSuccess
        }
        // Unaided: the potatoes are so many, not so much. 1903.6179 / 4 and 148.7 / 4, and one to review.
        waitText("Partial estimate: 476 kcal · 37 g protein")
        compose.onNodeWithTag("nutrition-review").assertTextEquals("Review 1 ingredient")
        compose.onRoot().captureRoboImage(Shots.path("recipe-nutrition-light.png"))
        compose.onNodeWithTag("nutrition-review").performClick()
        wait("nutrition-review-screen")
        compose.onNodeWithTag("nutrition-line-4").performClick()
        compose.onNodeWithTag("nutrition-grams").performScrollTo().performTextInput("300")
        compose.onNodeWithTag("nutrition-save").performScrollTo().performClick()
        // Counted now, in the review and on the card behind it: 2149.6179 / 4 = 537.4; 154.4 / 4 = 38.6.
        waitText("Potatoes, old, raw, flesh only · 300 g · 246 kcal · yours")
        compose.onNodeWithTag("nutrition-back").performClick()
        waitText("About 537 kcal · 39 g protein")
        compose.onNodeWithTag("nutrition-review").assertDoesNotExist()
        // It makes five, really: 2149.6179 / 5 = 429.92; 154.4 / 5 = 30.88.
        compose.onNodeWithTag("nutrition-details").performClick()
        compose.onNodeWithTag("nutrition-ingredients").performScrollTo().performClick()
        compose.onNodeWithTag("nutrition-portions").performClick()
        compose.onNodeWithTag("portions-field").performTextReplacement("5")
        compose.onNodeWithTag("portions-save").performClick()
        waitText("You make 5 portions")
        compose.onNodeWithTag("nutrition-back").performClick()
        waitText("About 430 kcal · 31 g protein")
        compose.onRoot().captureRoboImage(Shots.path("recipe-nutrition-corrected-light.png"))

        runBlocking {
            // Kept, with the recipe's library entry.
            val source = c.repository.nutritionSource(key)!!
            assertEquals("300", source.edits.lines.single().grams)
            assertEquals("5", source.edits.portions?.portions)
            // The recipe says what it said: its lines, and that it serves four.
            assertEquals(saidBefore, c.repository.librarySource(source.recipeId))
            assertEquals(4, c.repository.observeLibrary().first().single { it.key == key }.servings)
            // And the list, its ticks, its revs and the week's plan are exactly as they were.
            assertEquals(before, shopping(c))
            assertTrue(c.repository.snapshot().ticks.isNotEmpty())
        }
    }

    /** Closed and opened again (a new view model over the same database): what was said is still there. */
    @Test
    fun whatWasSaidIsThereWhenTheAppComesBack() {
        val c = saved()
        runBlocking {
            val vm = RecipesViewModel(c)
            val n = c.repository.nutritionSource(key)!!
            assertEquals(0, n.edits.lines.size)
            val calc = NutritionCalculator()
            val asked = calc.estimate(n.lines, n.locale, n.servings, n.edits)
            vm.correctNutrition(key, asked.lines[4].key.let { LineEdit(it.hash, it.nth, it.of, grams = "300") }).join()
            vm.setPortionsMade(key, "5").join()
            // Something impossible is not kept, and what was there stays.
            vm.setPortionsMade(key, "0").join()
            val again = c.repository.nutritionSource(key)!!
            val told = calc.estimate(again.lines, again.locale, again.servings, again.edits)
            assertEquals(PortionsFrom.CONFIRMED, told.portionsFrom)
            assertEquals("430", told.perPortion!![Nutrient.ENERGY].amount.rounded().toPlainString())
            vm.setPortionsMade(key, null).join()
            vm.clearNutrition(key, asked.lines[4].key).join()
            assertTrue(c.repository.nutritionSource(key)!!.edits.isEmpty)
        }
    }
}
