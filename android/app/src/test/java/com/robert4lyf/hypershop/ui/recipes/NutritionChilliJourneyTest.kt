package com.robert4lyf.hypershop.ui.recipes

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.robert4lyf.hypershop.core.model.ParsedBy
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.nutrition.Caveat
import com.robert4lyf.hypershop.core.nutrition.Nutrient
import com.robert4lyf.hypershop.core.nutrition.NutritionCalculator
import com.robert4lyf.hypershop.core.nutrition.Outcome
import com.robert4lyf.hypershop.core.parse.RuleParser
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.testutil.Shots
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.ui.HyperShopApp
import com.robert4lyf.hypershop.ui.Routes
import com.robert4lyf.hypershop.ui.theme.HyperShopTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Stage 4E, the way it is used: the pulled chicken and black bean chilli this was done for, by the ten lines that were
 * visible on its review, through the app itself. The Recipes tab, its page, its nutrition card, the review: a side of
 * each "A or B" line chosen in one tap, the thighs weighed once and remembered, the tin's drained weight from its
 * label, what was left out agreed to. Then another recipe with the same thighs, which is not asked.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
class NutritionChilliJourneyTest {
    @get:Rule val compose = createComposeRule()

    private val key = "https://example.com/pulled-chicken-and-black-bean-chilli"
    private val lines =
        listOf(
            "4 boneless, skinless chicken thighs",
            "3 tbsp chipotle in adobo or 1 tsp chipotle paste",
            "350g passata",
            "½ chicken stock shot or cube",
            "400g can black beans drained but not rinsed",
            "2 tbsp sunflower oil",
            "2 onions sliced",
            "3 garlic cloves finely chopped",
            "½ lime juiced",
            "1 tbsp oregano",
        )

    private fun saved(): AppContainer {
        val c = TestContainer.create()
        runBlocking {
            c.awaitReady()
            store(c, key, "Pulled chicken and black bean chilli", lines)
        }
        return c
    }

    private suspend fun store(
        c: AppContainer,
        url: String,
        title: String,
        said: List<String>,
    ) {
        val parser = RuleParser(c.catalog)
        val s = c.repository.storeRecipe(url, title, 4, UnitLocale.METRIC, "WEB", ParsedBy.RULES, null, false, said.map(parser::parse))
        c.repository.saveToLibrary(s.recipe.id, null)
    }

    private fun wait(tag: String) =
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    private fun gone(tag: String) =
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isEmpty() }

    private fun waitText(text: String) =
        compose.waitUntil(10_000) { compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    private fun toTheCard(c: AppContainer) {
        compose.setContent { HyperShopTheme(dynamicColor = false) { HyperShopApp(c, rememberNavController()) } }
        wait("tab-${Routes.RECIPES}")
        compose.onNode(hasTestTag("tab-${Routes.RECIPES}"), useUnmergedTree = true).performClick()
        wait("lib-$key")
        compose.onNodeWithTag("lib-$key").performClick()
        wait("recipe-detail")
        compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithTag("recipe-detail").performScrollToNode(hasTestTag("nutrition-card")) }.isSuccess
        }
    }

    /** Line [i] of the review says [text], wherever in the list it now is (what is left out goes to the end). */
    private fun says(
        i: Int,
        text: String,
    ) = compose.waitUntil(10_000) {
        runCatching { compose.onNodeWithTag("nutrition-review-list").performScrollToNode(hasTestTag("nutrition-line-$i")) }.isSuccess &&
            compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun line(i: Int) {
        compose.onNodeWithTag("nutrition-review-list").performScrollToNode(hasTestTag("nutrition-line-$i"))
        compose.onNodeWithTag("nutrition-line-$i").performClick()
        wait("nutrition-editor")
    }

    private fun estimate(
        c: AppContainer,
        url: String = key,
    ) = runBlocking {
        c.repository.nutritionSource(url)!!.let { NutritionCalculator().estimate(it.lines, it.locale, it.servings, it.edits, it.usual) }
    }

    @Test
    fun fromFourQuestionsToAnEstimateThatSaysAbout() {
        val c = saved()
        toTheCard(c)
        // Unaided: passata, oil, onions, garlic, lime juice and the oregano are in it (489.2 kcal / 4), and four are asked.
        waitText("Partial estimate: 122 kcal · 2.4 g protein")
        compose.onNodeWithTag("nutrition-review").assertTextEquals("Review 4 ingredients")
        compose.onRoot().captureRoboImage(Shots.path("recipe-nutrition-chilli-asked-light.png"))
        compose.onNodeWithTag("nutrition-review").performClick()
        wait("nutrition-review-screen")
        compose.onRoot().captureRoboImage(Shots.path("recipe-nutrition-chilli-review-light.png"))
        // Passata is counted, and says whose figures: not CoFID's concentrated "Tomato puree".
        compose.onNodeWithTag("nutrition-review-list").performScrollToNode(hasTestTag("nutrition-line-2"))
        compose.onNodeWithText("Tomato, puree, canned (USDA) · 350 g · 122 kcal", useUnmergedTree = true).assertExists()

        // The chipotle: which one? Nothing else is asked until that is said, and one tap says it.
        line(1)
        compose.onNodeWithTag("nutrition-options").assertIsDisplayed()
        compose.onNodeWithText("3 tbsp chipotle in adobo").assertIsDisplayed()
        compose.onNodeWithText("1 tsp chipotle paste").assertIsDisplayed()
        compose.onNodeWithTag("nutrition-grams").assertDoesNotExist()
        compose.onNodeWithTag("nutrition-food-search").assertDoesNotExist()
        compose.onRoot().captureRoboImage(Shots.path("recipe-nutrition-choice-light.png"))
        compose.onNodeWithTag("nutrition-option-1").performClick()
        gone("nutrition-editor")
        // Chosen, it is the paste by its own teaspoon: still not a food the table has, and it says so.
        says(1, "1 tsp chipotle paste · Not a food in the table")

        // The stock: the cube. A cube is a seasoning with no weight: left out, and listed.
        line(3)
        compose.onNodeWithText("½ chicken stock shot").assertIsDisplayed()
        compose.onNodeWithTag("nutrition-option-1").performClick()
        gone("nutrition-editor")
        says(3, "½ chicken stock cube · Seasoning with no weight: left out")

        // The thighs: four weighed 400 g. Ticked, one is 100 g for every recipe that says the same.
        line(0)
        compose.onNodeWithTag("nutrition-grams").performScrollTo().performTextInput("400")
        compose.onNodeWithTag("nutrition-remember").performScrollTo().performClick()
        compose.onNodeWithTag(
            "nutrition-each",
        ).performScrollTo().assertTextEquals("One weighs, g", "100", "Without shell, bone, skin or peel")
        compose.onNodeWithTag("nutrition-remember-preview").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("nutrition-save").performScrollTo().performClick()
        gone("nutrition-editor")
        says(0, "Chicken, dark meat, raw · 400 g · 436 kcal · yours")

        // The beans: a 400 g can is the can. It asks for the drained weight, from the label, and drains nothing itself.
        compose.onNodeWithTag("nutrition-review-list").performScrollToNode(hasTestTag("nutrition-line-4"))
        compose.onNodeWithText("Needs its drained weight", useUnmergedTree = true).assertExists()
        line(4)
        compose.onNodeWithTag("nutrition-grams").performScrollTo().assertTextEquals("Drained weight, g", "", "From the tin's label")
        compose.onRoot().captureRoboImage(Shots.path("recipe-nutrition-drained-light.png"))
        compose.onNodeWithTag("nutrition-grams").performTextInput("240")
        compose.onNodeWithTag("nutrition-save").performScrollTo().performClick()
        gone("nutrition-editor")
        says(4, "Beans, black, canned, sodium added, drained and rinsed (USDA) · 240 g · 277 kcal · yours")
        // Whose figures: said on the line's own page.
        line(4)
        compose.onNodeWithTag("nutrition-food-source")
            .assertTextEquals("USDA FoodData Central 2644285. US figures: a UK product may differ.")
        compose.onNodeWithTag("nutrition-cancel").performScrollTo().performClick()
        gone("nutrition-editor")

        // The paste, from its pack: 10 kcal and 0.3 g protein in the teaspoon.
        line(1)
        compose.onNodeWithTag("nutrition-label").performScrollTo().performClick()
        compose.onNodeWithTag("label-portion").performScrollTo().performClick()
        compose.onNodeWithTag("label-kcal").performScrollTo().performTextInput("10")
        compose.onNodeWithTag("label-protein").performScrollTo().performTextInput("0.3")
        compose.onNodeWithTag("nutrition-save").performScrollTo().performClick()
        gone("nutrition-editor")
        says(1, "1 tsp chipotle paste · From the label · 10 kcal")
        compose.onNodeWithTag("nutrition-back").performClick()

        // Nothing left to review. The cube is left out and not agreed to: "so far", not "about".
        waitText("Estimated so far: 303 kcal · 27 g protein")
        compose.onNodeWithTag("nutrition-review").assertDoesNotExist()
        compose.onNodeWithTag("nutrition-omitted").assertTextEquals("1 left out").performClick()
        wait("nutrition-review-screen")
        compose.onNodeWithTag("nutrition-review-list").performScrollToNode(hasTestTag("nutrition-omitted-ok"))
        compose.onNodeWithTag("nutrition-omitted-ok").performClick()
        waitText("You agreed to leave these out")
        compose.onNodeWithTag("nutrition-back").performClick()
        // 1211.36 / 4 = 302.84 kcal; 109.95 / 4 = 27.49 g.
        waitText("About 303 kcal · 27 g protein")
        compose.onRoot().captureRoboImage(Shots.path("recipe-nutrition-chilli-done-light.png"))

        val n = estimate(c)
        assertEquals(emptyList<Int>(), n.toReview.map { it.index })
        assertTrue(n.complete(Nutrient.ENERGY) && n.complete(Nutrient.PROTEIN))
        assertEquals("1211.4", n.batch[Nutrient.ENERGY].amount.rounded(1).toPlainString())
        // What was kept: the thighs' weight, the paste with its label, the cube, and the tin's drained weight.
        val kept = runBlocking { c.repository.nutritionSource(key)!!.edits }
        assertEquals(setOf("400", "240", null), kept.lines.map { it.grams }.toSet())
        assertEquals(setOf("½ chicken stock cube", "1 tsp chipotle paste"), kept.lines.mapNotNull { it.option }.toSet())
        assertEquals("1 tsp chipotle paste", kept.lines.single { it.label != null }.option)
        // And one thing remembered: what one such thigh weighs.
        val usual = runBlocking { c.repository.usual().entries }
        assertEquals("1 boneless skinless chicken thigh = 100 g", NutritionText.usualTitle(usual.single()))

        // Another recipe that says the same of its thighs is not asked: six are 600 g, yours, and said to be.
        val other = "https://example.com/chicken-traybake"
        runBlocking { store(c, other, "Chicken traybake", listOf("6 boneless, skinless chicken thighs", "2 onions")) }
        val traybake = estimate(c, other)
        assertEquals(emptyList<Int>(), traybake.toReview.map { it.index })
        val thighs = traybake.lines[0].outcome as Outcome.Counted
        assertEquals("600", thighs.grams!!.rounded().toPlainString())
        assertEquals(setOf(Caveat.USUAL_WEIGHT), thighs.caveats)
        // One that says something else of them (skin on, or no word of bone or skin) is another line, and is asked.
        runBlocking { store(c, "https://example.com/other", "Other", listOf("6 chicken thighs", "6 chicken thighs, skin on")) }
        assertEquals(listOf(0, 1), estimate(c, "https://example.com/other").toReview.map { it.index })
    }

    /** A small phone with its text at 200%: each thing the journey taps is there to be tapped, whole. */
    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h568dp-xhdpi", fontScale = 2f)
    fun onASmallPhoneWithLargeTextEveryControlIsReachable() {
        val c = saved()
        toTheCard(c)
        compose.onNodeWithTag("nutrition-review").performScrollTo().assertIsDisplayed().performClick()
        wait("nutrition-review-screen")
        compose.onRoot().captureRoboImage(Shots.path("recipe-nutrition-chilli-review-small-200.png"))
        line(1)
        compose.onNodeWithTag("nutrition-option-0").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("nutrition-option-1").performScrollTo().assertIsDisplayed()
        compose.onRoot().captureRoboImage(Shots.path("recipe-nutrition-choice-small-200.png"))
        compose.onNodeWithTag("nutrition-exclude").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("nutrition-cancel").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("nutrition-option-1").performScrollTo().performClick()
        gone("nutrition-editor")
        says(1, "1 tsp chipotle paste · Not a food in the table")
        line(4)
        compose.onNodeWithTag("nutrition-grams").performScrollTo().assertIsDisplayed()
        compose.onRoot().captureRoboImage(Shots.path("recipe-nutrition-drained-small-200.png"))
        compose.onNodeWithTag("nutrition-grams").performTextInput("240")
        compose.onNodeWithTag("nutrition-save").performScrollTo().assertIsDisplayed().performClick()
        gone("nutrition-editor")
        says(4, "Beans, black, canned, sodium added, drained and rinsed (USDA) · 240 g · 277 kcal · yours")
        line(0)
        compose.onNodeWithTag("nutrition-grams").performScrollTo().performTextInput("400")
        compose.onNodeWithTag("nutrition-remember").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithTag("nutrition-each").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("nutrition-remember-preview").performScrollTo().assertIsDisplayed()
        compose.onRoot().captureRoboImage(Shots.path("recipe-nutrition-remember-thigh-small-200.png"))
        compose.onNodeWithTag("nutrition-save").performScrollTo().assertIsDisplayed().performClick()
        gone("nutrition-editor")
        says(0, "Chicken, dark meat, raw · 400 g · 436 kcal · yours")
    }
}
