package com.robert4lyf.hypershop.ui.recipes

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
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
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.robert4lyf.hypershop.core.model.ParsedBy
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.nutrition.LabelBasis
import com.robert4lyf.hypershop.core.nutrition.LabelEdit
import com.robert4lyf.hypershop.core.nutrition.LineEdit
import com.robert4lyf.hypershop.core.nutrition.NutritionCalculator
import com.robert4lyf.hypershop.core.nutrition.NutritionEdits
import com.robert4lyf.hypershop.core.nutrition.NutritionReferenceLoader
import com.robert4lyf.hypershop.core.nutrition.UsualEntry
import com.robert4lyf.hypershop.core.parse.RuleParser
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.testutil.Shots
import com.robert4lyf.hypershop.testutil.TestContainer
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

/**
 * [4E-3] Through the app itself: a label typed for one side of an "A or B" line goes by that side's weight, is still
 * there when the page is opened again, and goes when the other side is chosen; and a tin's drained weight, remembered
 * once, is put in by one tap on another recipe and is not counted until it is.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
class NutritionChoiceJourneyTest {
    @get:Rule val compose = createComposeRule()

    private val stew = "https://example.com/stew"
    private val soup = "https://example.com/soup"

    private fun saved(): AppContainer {
        val c = TestContainer.create()
        runBlocking {
            c.awaitReady()
            store(c, stew, "Stew", listOf("200g zorb paste or 50g quix paste", "400g can black beans, drained", "1 tsp zorb or 2 tsp quix"))
            store(c, soup, "Soup", listOf("2 x 400g cans black beans, drained and rinsed"))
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

    private fun there(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun wait(tag: String) = compose.waitUntil(10_000) { there(tag) }

    private fun gone(tag: String) = compose.waitUntil(10_000) { !there(tag) }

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

    private fun tap(tag: String) = compose.onNodeWithTag(tag).performScrollTo().performClick()

    private fun type(
        tag: String,
        text: String,
    ) = compose.onNodeWithTag(tag).performScrollTo().performTextInput(text)

    private fun app(c: AppContainer) {
        compose.setContent { HyperShopTheme(dynamicColor = false) { HyperShopApp(c, rememberNavController()) } }
        wait("tab-${Routes.RECIPES}")
        compose.onNode(hasTestTag("tab-${Routes.RECIPES}"), useUnmergedTree = true).performClick()
    }

    private fun review(key: String) {
        wait("lib-$key")
        compose.onNodeWithTag("lib-$key").performClick()
        wait("recipe-detail")
        compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithTag("recipe-detail").performScrollToNode(hasTestTag("nutrition-card")) }.isSuccess
        }
        compose.onNodeWithTag("nutrition-review").performScrollTo().performClick()
        wait("nutrition-review-screen")
    }

    private fun kept(
        c: AppContainer,
        key: String,
    ): List<LineEdit> = runBlocking { c.repository.nutritionSource(key)!!.edits.lines }

    @Test
    fun aLabelGoesWithTheSideItWasTypedFor() {
        val c = saved()
        app(c)
        review(stew)
        line(0)
        tap("nutrition-option-1")
        gone("nutrition-editor")
        says(0, "50g quix paste · Not a food in the table")
        // The label, per 100 g, with no weight typed: it goes by the 50 g of this side, and says so.
        line(0)
        tap("nutrition-label")
        compose.onNodeWithTag("nutrition-option-1").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("nutrition-grams").performScrollTo().assertTextEquals("Weight eaten, g", "", "50 g in the recipe")
        type("label-kcal", "300")
        type("label-protein", "10")
        tap("nutrition-save")
        gone("nutrition-editor")
        says(0, "50g quix paste · From the label · 50 g · 150 kcal")
        // Opened again: the side and its label are both as they were left.
        line(0)
        compose.onNodeWithTag("nutrition-option-1").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("label-kcal").performScrollTo().assertTextEquals("Energy, kcal", "300")
        compose.onNodeWithTag("nutrition-options").performScrollTo()
        compose.onRoot().captureRoboImage(Shots.path("recipe-nutrition-choice-label-light.png"))
        // The other side is another thing: nothing of the label goes with it.
        tap("nutrition-option-0")
        gone("nutrition-editor")
        says(0, "200g zorb paste · Not a food in the table")
        kept(c, stew).single().let {
            assertEquals("200g zorb paste", it.option)
            assertNull(it.label)
        }
        // And a label for this side goes by its 200 g.
        line(0)
        tap("nutrition-label")
        type("label-kcal", "300")
        type("label-protein", "10")
        tap("nutrition-save")
        gone("nutrition-editor")
        says(0, "200g zorb paste · From the label · 200 g · 600 kcal")
    }

    @Test
    fun aTinsDrainedWeightIsPutInByATapAndNotBefore() {
        val c = saved()
        app(c)
        review(stew)
        line(1)
        type("nutrition-grams", "240")
        tap("nutrition-remember")
        compose.onNodeWithTag("nutrition-each").performScrollTo().assertTextEquals("One tin, drained, g", "240", "From the tin's label")
        compose.onNodeWithTag("nutrition-remember-preview").performScrollTo()
        compose.onNode(hasText("400 g tin = 240 g drained")).assertExists()
        compose.onNode(hasText("Offered when a saved recipe has this tin. Never used by itself.")).assertExists()
        tap("nutrition-save")
        gone("nutrition-editor")
        says(1, "Beans, black, canned, sodium added, drained and rinsed (USDA) · 240 g · 277 kcal · yours")
        assertEquals("400 g tin = 240 g drained", runBlocking { NutritionText.usualTitle(c.repository.usual().entries.single()) })
        // Nothing was said of the other recipe by that.
        assertEquals(emptyList<LineEdit>(), kept(c, soup))
    }

    @Test
    fun theOfferedTinIsOneTapOnAnotherRecipe() {
        val c = saved()
        runBlocking {
            val source = c.repository.nutritionSource(stew)!!
            val scope = NutritionCalculator().estimate(source.lines, source.locale, source.servings).lines[1].memory.weight!!
            val beans = NutritionReferenceLoader.default.food("black_beans_canned_drained")!!
            assertTrue(c.repository.rememberUsual(UsualEntry.weight(scope, beans, "240")!!, null))
        }
        app(c)
        review(soup)
        says(0, "Needs its drained weight")
        line(0)
        compose.onNodeWithTag("nutrition-offer-weight").performScrollTo().assertTextEquals("Use your usual: 240 g a tin, 480 g")
        compose.onRoot().captureRoboImage(Shots.path("recipe-nutrition-tin-offer-light.png"))
        // With the pack's figures on too: what is left of the tin is what they go by.
        tap("nutrition-label")
        compose.onNodeWithTag("nutrition-offer-weight").performScrollTo().assertIsDisplayed()
        tap("nutrition-label")
        tap("nutrition-offer-weight")
        tap("nutrition-save")
        gone("nutrition-editor")
        says(0, "Beans, black, canned, sodium added, drained and rinsed (USDA) · 480 g · 553 kcal · yours")
        assertEquals("480", kept(c, soup).single().grams)
    }

    /** [4E-4] The chilli's own beans with their pack's figures: never by the whole tin, which the page no longer offers. */
    @Test
    fun aPacksFiguresForADrainedTinAskWhatIsLeftInIt() {
        val c = saved()
        app(c)
        review(stew)
        line(1)
        tap("nutrition-label")
        compose.onNodeWithTag("nutrition-grams").performScrollTo().assertTextEquals("Drained weight, g", "", "From the tin's label")
        compose.onNode(hasText("400 g in the recipe")).assertDoesNotExist()
        type("label-kcal", "120")
        type("label-protein", "8")
        compose.onNodeWithTag("nutrition-save").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("nutrition-grams").performScrollTo()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage(Shots.path("recipe-nutrition-tin-label-light.png"))
        type("nutrition-grams", "240")
        tap("nutrition-save")
        gone("nutrition-editor")
        says(1, "From the label · 240 g · 288 kcal")
        // Opened again, both are as they were typed.
        line(1)
        compose.onNodeWithTag("nutrition-grams").performScrollTo().assertTextEquals("Drained weight, g", "240", "From the tin's label")
        compose.onNodeWithTag("label-kcal").performScrollTo().assertTextEquals("Energy, kcal", "120")
        assertEquals("240", kept(c, stew).single().grams)
    }

    /** One kept by an earlier version with no weight is not counted by the tin: it is asked, with its figures still there. */
    @Test
    fun aLabelKeptWithNoWeightForADrainedTinIsAskedAgain() {
        val c = saved()
        runBlocking {
            val source = c.repository.nutritionSource(stew)!!
            val key = NutritionCalculator().estimate(source.lines, source.locale, source.servings).lines[1].key
            val label = LabelEdit(LabelBasis.PER_100G, "120", "8")
            assertTrue(
                c.repository.setNutritionEdits(stew, NutritionEdits(lines = listOf(LineEdit(key.hash, key.nth, key.of, label = label)))),
            )
        }
        app(c)
        review(stew)
        says(1, "Needs its drained weight")
        line(1)
        compose.onNodeWithTag("label-kcal").performScrollTo().assertTextEquals("Energy, kcal", "120")
        compose.onNodeWithTag("nutrition-save").performScrollTo().assertIsNotEnabled()
        type("nutrition-grams", "240")
        tap("nutrition-save")
        gone("nutrition-editor")
        says(1, "From the label · 240 g · 288 kcal")
    }

    /** A small phone with its text at 200%: the side, the label's fields and the weight it needs can all be reached. */
    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h568dp-xhdpi", fontScale = 2f)
    fun aSidesLabelOnASmallPhoneWithLargeText() {
        val c = saved()
        app(c)
        review(stew)
        line(2)
        tap("nutrition-option-1")
        gone("nutrition-editor")
        // Kept, and only then opened again: a page opened before that is of the line as it was, and its Save is refused.
        says(2, "2 tsp quix · Not a food in the table")
        line(2)
        tap("nutrition-label")
        // Two teaspoons of it are no weight: figures per 100 g need one before they can be kept.
        compose.onNodeWithTag("nutrition-grams").performScrollTo().assertTextEquals("Weight eaten, g", "", "Needed").assertIsDisplayed()
        type("label-kcal", "200")
        type("label-protein", "5")
        compose.onNodeWithTag("nutrition-save").performScrollTo().assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithTag("label-portion").performScrollTo().assertIsDisplayed()
        type("nutrition-grams", "10")
        compose.waitForIdle()
        compose.onRoot().captureRoboImage(Shots.path("recipe-nutrition-choice-label-small-200.png"))
        compose.onNodeWithTag("nutrition-option-0").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("nutrition-option-1").performScrollTo().assertIsDisplayed().assertIsSelected()
        compose.onNodeWithTag("nutrition-save").performScrollTo().assertIsEnabled()
        tap("nutrition-save")
        gone("nutrition-editor")
        says(2, "2 tsp quix · From the label · 10 g · 20 kcal")
    }
}
