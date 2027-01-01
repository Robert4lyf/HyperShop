package com.robert4lyf.hypershop.ui.recipes

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.nutrition.LabelBasis
import com.robert4lyf.hypershop.core.nutrition.LabelEdit
import com.robert4lyf.hypershop.core.nutrition.LineEdit
import com.robert4lyf.hypershop.core.nutrition.LineKey
import com.robert4lyf.hypershop.core.nutrition.NutritionCalculator
import com.robert4lyf.hypershop.core.nutrition.NutritionEdits
import com.robert4lyf.hypershop.core.nutrition.NutritionReferenceLoader
import com.robert4lyf.hypershop.core.nutrition.PortionsEdit
import com.robert4lyf.hypershop.core.nutrition.RecipeNutrition
import com.robert4lyf.hypershop.core.parse.RuleParser
import com.robert4lyf.hypershop.testutil.Shots
import com.robert4lyf.hypershop.ui.theme.HyperShopTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Stage 4A: the nutrition card on a saved recipe's page, and the review behind it. The figures are those of
 * `NutritionCalculatorTest`'s worked recipe: 1903.6179 kcal and 148.7 g protein in the batch, for 4.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
class NutritionCardTest {
    @get:Rule val compose = createComposeRule()

    private val parser = RuleParser()
    private val calc = NutritionCalculator()
    private val worked = listOf("500g chicken breast", "300g basmati rice", "2 tbsp olive oil", "400g tin chopped tomatoes")

    private fun estimate(
        lines: List<String>,
        servings: Int? = 4,
        edits: NutritionEdits = NutritionEdits.NONE,
    ) = calc.estimate(parser.parseLines(lines), UnitLocale.METRIC, servings, edits)

    private val got = mutableListOf<String>()
    private val actions =
        NutritionActions(
            onLine = { said ->
                got += "line ${said.edit.copy(line = "", nth = 0, of = 1)}" +
                    said.remember.joinToString("") { " + ${NutritionText.usualTitle(it.entry)}" }
            },
            food = { NutritionReferenceLoader.default.food(it) },
            onClear = { got += "clear ${it.nth}" },
            onPortions = { got += "portions $it" },
            onOmitted = { got += "omitted $it" },
            search = { NutritionReferenceLoader.default.search(it) },
        )

    private fun show(
        n: RecipeNutrition,
        a: NutritionActions = actions,
    ) = compose.setContent {
        HyperShopTheme(dynamicColor = false) {
            Column(Modifier.verticalScroll(rememberScrollState())) { NutritionCard("Chicken and rice", n, a) }
        }
    }

    private val inEditor = hasAnyAncestor(hasTestTag("nutrition-editor"))

    private fun spoken() =
        compose.onNodeWithTag("nutrition-figures").fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.single()

    @Test
    fun aPortionsEnergyAndProteinInOneLineAndNothingElseUntilAsked() {
        show(estimate(worked))
        compose.onNodeWithText("Nutrition per portion", useUnmergedTree = true).assertExists()
        // 1903.6179 / 4 = 475.904; 148.7 / 4 = 37.175.
        compose.onNodeWithText("About 476 kcal · 37 g protein", useUnmergedTree = true).assertExists()
        assertEquals("Estimated nutrition per portion: about 476 kilocalories, 37 grams of protein.", spoken())
        // Nothing to review: no such button, and no details until they are asked for.
        compose.onNodeWithTag("nutrition-review").assertDoesNotExist()
        compose.onNodeWithTag("nutrition-set-portions").assertDoesNotExist()
        compose.onNodeWithTag("nutrition-more").assertDoesNotExist()
        compose.onAllNodesWithText("Fat", substring = true).assertCountEquals(0)
        compose.onRoot().captureRoboImage(Shots.path("nutrition-card-light.png"))
        compose.onNodeWithTag("nutrition-details").assertHeightIsAtLeast(48.dp).performClick()
        // 34.58279 / 4; carbohydrate by weight, 242.76 / 4; 6.5 / 4.
        compose.onNodeWithText("About 8.6 g").assertExists()
        compose.onNodeWithText("About 61 g").assertExists()
        compose.onNodeWithText("About 1.6 g").assertExists()
        compose.onNodeWithText("The recipe serves 4").assertExists()
        compose.onNodeWithText("1 amount estimated from the recipe").assertExists()
        // Where the figures are from, and that they are an estimate.
        compose.onNodeWithText(NutritionText.SOURCE).assertExists()
        for (said in listOf("CoFID 2021", "Public Health England", "Open Government Licence", "USDA FoodData Central", "estimate")) {
            assertTrue(said, said in NutritionText.SOURCE)
        }
        compose.onRoot().captureRoboImage(Shots.path("nutrition-card-details-light.png"))
        compose.onNodeWithTag("nutrition-details").performClick()
        compose.onNodeWithTag("nutrition-more").assertDoesNotExist()
    }

    @Test
    fun aRecipeWithGapsSaysAtLeastAndHowManyToReview() {
        show(estimate(worked + listOf("2 large potatoes", "1 jar tikka masala sauce", "salt and pepper, to taste")))
        // The same counted figure, said as what it is: a part, short of two ingredients. Not "at least": a range
        // counted half way and a typical weight are not floors.
        compose.onNodeWithText("Partial estimate: 476 kcal · 37 g protein", useUnmergedTree = true).assertExists()
        compose.onAllNodesWithText("At least", substring = true, useUnmergedTree = true).assertCountEquals(0)
        compose.onNodeWithTag("nutrition-omitted").assertTextEquals("1 left out").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("nutrition-review").assertTextEquals("Review 2 ingredients").assertHeightIsAtLeast(48.dp)
        assertEquals(
            "Estimated nutrition per portion: partial estimate, 476 kilocalories, 37 grams of protein. " +
                "2 ingredients to review. 1 left out.",
            spoken(),
        )
        compose.onAllNodesWithText("About", substring = true).assertCountEquals(0)
        compose.onNodeWithTag("nutrition-details").performClick()
        compose.onNodeWithText("8.6 g, partial").assertExists()
        compose.onNodeWithText("Left out: 1 seasoning").assertExists()
        compose.onRoot().captureRoboImage(Shots.path("nutrition-card-partial-light.png"))
    }

    @Test
    fun nothingCountedIsNotYetAndNeverNought() {
        show(estimate(listOf("2 large potatoes", "1 jar tikka masala sauce")))
        compose.onNodeWithText(NutritionText.NOT_YET, useUnmergedTree = true).assertExists()
        compose.onAllNodesWithText("0 kcal", substring = true, useUnmergedTree = true).assertCountEquals(0)
        compose.onNodeWithTag("nutrition-review").assertTextEquals("Review 2 ingredients")
        assertEquals("Estimated nutrition per portion: not worked out yet. 2 ingredients to review.", spoken())
        compose.onNodeWithTag("nutrition-details").performClick()
        compose.onAllNodesWithText("Fat", substring = true).assertCountEquals(0)
    }

    @Test
    fun aFigureTheTableLacksIsNotKnownAndOneFromALabelStaysShort() {
        // Tofu's fibre is "N" in the table.
        show(estimate(listOf("200g tofu")))
        compose.onNodeWithText("About 37 kcal · 4.1 g protein", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("nutrition-details").performClick()
        compose.onNodeWithText("Not known").assertExists()
        compose.onNodeWithText("About 2.1 g").assertExists()
    }

    @Test
    fun aFigureNobodyHasIsSaidToBeNotKnownAndNeverShownAsNought() {
        // Five spice, weighed: CoFID has its protein (9.5) and no energy ("N"). 0.95 / 4.
        show(estimate(listOf("10g chinese five spice")))
        compose.onNodeWithText("Partial estimate: energy not known · 0.2 g protein", useUnmergedTree = true).assertExists()
        compose.onAllNodesWithText("0 kcal", substring = true, useUnmergedTree = true).assertCountEquals(0)
        assertEquals("Estimated nutrition per portion: partial estimate, energy not known, 0.2 grams of protein.", spoken())
        compose.onNodeWithTag("nutrition-details").performClick()
        // Its carbohydrate is "N" too; its fat is known: 8.7, so 0.87 / 4.
        compose.onAllNodesWithText("Not known").assertCountEquals(2)
        compose.onNodeWithText("0.2 g, partial").assertDoesNotExist()
        compose.onNodeWithText("About 0.2 g").assertExists()
    }

    @Test
    fun aTraceIsSaidToBeATraceAndNotNought() {
        // Olive oil's protein is "Tr" in the table: 899 / 4 kcal, and a trace.
        show(estimate(listOf("100g olive oil")))
        compose.onNodeWithText("About 225 kcal · a trace of protein", useUnmergedTree = true).assertExists()
        compose.onAllNodesWithText("0 g protein", substring = true, useUnmergedTree = true).assertCountEquals(0)
        assertEquals("Estimated nutrition per portion: about 225 kilocalories, a trace of protein.", spoken())
    }

    @Test
    fun anAgreementKeptForAnotherListIsNotShownAsOne() {
        val lines = worked + listOf("1 tsp ground cumin", "50g parmesan, grated (optional)")
        val n = estimate(lines)
        // Agreed while the parmesan was "not eaten"; that has been taken back since, so two are left out, not one.
        val key = n.lines[5].key
        val notEaten = LineEdit(key.hash, key.nth, key.of, excluded = true)
        val then = estimate(lines, edits = NutritionEdits(lines = listOf(notEaten)))
        show(estimate(lines, edits = NutritionEdits(agreed = then.omittedToken)))
        compose.onNodeWithText("Estimated so far: 476 kcal · 37 g protein", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("nutrition-omitted").assertTextEquals("2 left out").performClick()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("nutrition-omitted-ok"))
        compose.onNodeWithTag("nutrition-omitted-undo").assertDoesNotExist()
        compose.onNodeWithTag("nutrition-omitted-ok").performClick()
        // What is agreed to now is the list of two.
        assertEquals(listOf("omitted ${n.omittedToken}"), got)
        assertTrue(n.omittedToken != then.omittedToken)
    }

    @Test
    fun whatTheAppLeftOutIsSaidAndAgreedToOnceForAll() {
        val lines = worked + listOf("1 tsp ground cumin", "50g parmesan, grated (optional)", "salt")
        val n = estimate(lines)
        var shown by mutableStateOf(n)
        compose.setContent {
            HyperShopTheme(dynamicColor = false) {
                Column(Modifier.verticalScroll(rememberScrollState())) { NutritionCard("Chicken and rice", shown, actions) }
            }
        }
        // Everything asked is answered, and two lines were left out by the app: not called complete.
        compose.onNodeWithText("Estimated so far: 476 kcal · 37 g protein", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("nutrition-review").assertDoesNotExist()
        assertEquals("Estimated nutrition per portion: estimated so far, 476 kilocalories, 37 grams of protein. 2 left out.", spoken())
        compose.onNodeWithTag("nutrition-omitted").assertTextEquals("2 left out").performClick()
        // Listed apart from the salt, which is nothing, and agreed to with one tap.
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("nutrition-omitted-ok"))
        compose.onNodeWithText("Left out (2)").assertExists()
        compose.onNodeWithText("Seasoning with no weight: left out").assertExists()
        compose.onNodeWithText("Optional: left out").assertExists()
        // The agreement is under the lines it is an agreement to, not before them.
        val last = compose.onNodeWithTag("nutrition-line-5").fetchSemanticsNode().boundsInRoot
        val button = compose.onNodeWithTag("nutrition-omitted-ok").fetchSemanticsNode().boundsInRoot
        assertTrue("$button under $last", button.top >= last.bottom)
        // And it is to that list: what is sent is what the list on the screen is known by.
        compose.onNodeWithTag("nutrition-omitted-ok").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("omitted ${n.omittedToken}"), got)
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Not eaten, or nothing in it (1)"))
        compose.onNodeWithText("Nothing in it").assertExists()
        // Agreed: now it is the estimate.
        shown = estimate(lines, edits = NutritionEdits(agreed = n.omittedToken))
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("nutrition-omitted-undo"))
        compose.onNodeWithTag("nutrition-omitted-undo").performClick()
        assertEquals(listOf("omitted ${n.omittedToken}", "omitted null"), got)
        compose.onNodeWithTag("nutrition-back").performClick()
        compose.onNodeWithText("About 476 kcal · 37 g protein", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("nutrition-omitted").assertDoesNotExist()
        compose.onNodeWithTag("nutrition-details").performClick()
        compose.onNodeWithText("Left out: 1 seasoning, 1 optional (agreed)").assertExists()
        compose.onNodeWithText("Nothing in it: 1").assertExists()
    }

    @Test
    fun aTypicalWeightSaysSoAndWhereItIsFrom() {
        show(estimate(worked + listOf("2 onions")))
        // Two onions at USDA's 143 g: counted, nothing asked. (1903.6179 + 100.1) / 4 = 500.93.
        compose.onNodeWithText("About 501 kcal · 38 g protein", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("nutrition-details").performClick()
        compose.onNodeWithText("2 amounts estimated from the recipe").assertExists()
        compose.onNodeWithTag("nutrition-ingredients").performClick()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("nutrition-line-4"))
        compose.onNodeWithText("Onions, raw · 286 g · 100 kcal · typical weight").assertExists()
        compose.onNodeWithTag("nutrition-line-4").performClick()
        compose.onNodeWithTag("nutrition-typical")
            .assertTextEquals("USDA FoodData Central 790646: Onions, yellow, raw, Onion Edible, 143 g")
        // And it is yours to overrule.
        compose.onNodeWithTag("nutrition-grams").performScrollTo().performTextInput("310")
        compose.onNodeWithTag("nutrition-save").performScrollTo().performClick()
        assertEquals(listOf("line " + LineEdit("", grams = "310")), got)
    }

    @Test
    fun withoutPortionsItIsTheWholeRecipeAndAsksForThem() {
        val n = estimate(worked, servings = null)
        show(n)
        compose.onNodeWithText("Nutrition for the whole recipe", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("About 1,904 kcal · 149 g protein", useUnmergedTree = true).assertExists()
        assertEquals(
            "Estimated nutrition for the whole recipe: about 1904 kilocalories, 149 grams of protein. Portions not set.",
            spoken(),
        )
        compose.onNodeWithTag("nutrition-set-portions").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithTag("portions-save").assertIsNotEnabled()
        compose.onNodeWithTag("portions-field").performTextInput("0")
        compose.onNodeWithTag("portions-save").assertIsNotEnabled()
        compose.onNodeWithTag("portions-field").performTextReplacement("6")
        compose.onNodeWithTag("portions-save").assertIsEnabled().performClick()
        assertEquals(listOf("portions 6"), got)
    }

    @Test
    fun portionsYouConfirmAreSaidToBeYoursAndCanGoBackToTheRecipes() {
        val n = estimate(worked)
        show(estimate(worked, edits = NutritionEdits(portions = PortionsEdit(n.recipe, "6"))))
        // 1903.6179 / 6 = 317.27; 148.7 / 6 = 24.78.
        compose.onNodeWithText("About 317 kcal · 25 g protein", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("nutrition-details").performClick()
        compose.onNodeWithText("You make 6 portions").assertExists()
        compose.onNodeWithTag("nutrition-ingredients").performClick()
        compose.onNodeWithTag("nutrition-portions").performClick()
        compose.onNodeWithTag("portions-clear").performClick()
        assertEquals(listOf("portions null"), got)
    }

    @Test
    fun reviewingALineGivesItsWeightItsFoodOrLeavesItOut() {
        show(estimate(worked + listOf("2 large potatoes", "200g chickpeas", "1 jar tikka masala sauce", "salt and pepper, to taste")))
        compose.onNodeWithTag("nutrition-review").assertTextEquals("Review 3 ingredients").performClick()
        compose.onNodeWithText("To review (3)").assertExists()
        compose.onNodeWithText("Counted (4)").assertExists()
        compose.onNodeWithTag("nutrition-review-screen").captureRoboImage(Shots.path("nutrition-review-light.png"))
        val list = hasScrollToNodeAction()
        // The potatoes: what they weighed.
        compose.onNode(list).performScrollToNode(hasTestTag("nutrition-line-4"))
        compose.onNodeWithTag("nutrition-line-4").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNode(hasText("Needs a weight") and inEditor).assertExists()
        // It knows what they are; it doesn't know what two of them weigh.
        compose.onNodeWithTag("nutrition-food-now").assertTextEquals("Potatoes, old, raw, flesh only")
        compose.onNodeWithTag("nutrition-grams").performScrollTo().performTextInput("300")
        compose.onNodeWithTag("nutrition-grams").assertTextContains("300")
        compose.onRoot().captureRoboImage(Shots.path("nutrition-editor-light.png"))
        compose.onNodeWithTag("nutrition-save").performScrollTo().performClick()
        // The chickpeas: dried, cooked or tinned? One of the three the table has.
        compose.onNode(list).performScrollToNode(hasTestTag("nutrition-line-5"))
        compose.onNodeWithTag("nutrition-line-5").performClick()
        compose.onNode(hasText("Which one?") and inEditor).assertExists()
        compose.onNodeWithTag("nutrition-food-chickpeas_boiled").performScrollTo().performClick()
        compose.onNodeWithTag("nutrition-save").performScrollTo().performClick()
        // The jar: not in the table. Left out.
        compose.onNode(list).performScrollToNode(hasTestTag("nutrition-line-6"))
        compose.onNodeWithTag("nutrition-line-6").performClick()
        compose.onNodeWithTag("nutrition-exclude").performClick()
        compose.onNodeWithTag("nutrition-grams").assertDoesNotExist()
        compose.onNodeWithTag("nutrition-save").performScrollTo().performClick()
        assertEquals(
            listOf(
                "line " + LineEdit("", grams = "300"),
                "line " + LineEdit("", food = "chickpeas_boiled"),
                "line " + LineEdit("", excluded = true),
            ),
            got,
        )
        compose.onNodeWithTag("nutrition-back").performClick()
        compose.onNodeWithTag("nutrition-review-screen").assertDoesNotExist()
    }

    @Test
    fun aPacksLabelIsTypedAndOneThatCannotBeRightIsNotSaved() {
        show(estimate(listOf("350g tikka masala sauce")))
        compose.onNodeWithTag("nutrition-review").performClick()
        compose.onNodeWithTag("nutrition-line-0").performClick()
        compose.onNode(hasText("Not a food in the table") and inEditor).assertExists()
        compose.onNodeWithTag("nutrition-label").performClick()
        // Nothing typed yet: not wrong, and not to be saved.
        compose.onNodeWithTag("nutrition-save").assertIsNotEnabled()
        compose.onNodeWithTag("nutrition-problem").assertDoesNotExist()
        compose.onNodeWithTag("label-kcal").performScrollTo().performTextInput("950")
        compose.onNodeWithTag("label-protein").performScrollTo().performTextInput("1.5")
        compose.onNodeWithTag("nutrition-problem").assertTextEquals("More than 900 kcal in 100 g")
        compose.onNodeWithTag("nutrition-save").assertIsNotEnabled()
        // A minus sign, a letter: not typed at all. A comma is a point.
        compose.onNodeWithTag("label-kcal").performTextReplacement("-9x5")
        compose.onNodeWithTag("label-fat").performScrollTo().performTextInput("6,0")
        compose.onNodeWithTag("label-carbohydrate").performScrollTo().performTextInput("8")
        compose.onNodeWithTag("nutrition-problem").assertDoesNotExist()
        compose.onNodeWithTag("nutrition-save").performScrollTo().assertIsEnabled().performClick()
        assertEquals(listOf("line " + LineEdit("", label = LabelEdit(LabelBasis.PER_100G, "95", "1.5", "6.0", "8"))), got)
    }

    @Test
    fun aCorrectionIsShownAsYoursAndCanBeUndone() {
        val asked = estimate(worked + listOf("2 large potatoes"))
        val key: LineKey = asked.lines[4].key
        val weighed = NutritionEdits(lines = listOf(LineEdit(key.hash, key.nth, key.of, grams = "300")))
        val told = estimate(worked + listOf("2 large potatoes"), edits = weighed)
        show(told)
        // 300 g of potato at 82 kcal and 1.9 g protein: 2149.6179 / 4 = 537.4; 154.4 / 4 = 38.6.
        compose.onNodeWithText("About 537 kcal · 39 g protein", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("nutrition-review").assertDoesNotExist()
        compose.onNodeWithTag("nutrition-details").performClick()
        compose.onNodeWithTag("nutrition-ingredients").performClick()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("nutrition-line-4"))
        compose.onNodeWithText("Potatoes, old, raw, flesh only · 300 g · 246 kcal · yours").assertExists()
        compose.onNodeWithTag("nutrition-line-4").performClick()
        compose.onNodeWithTag("nutrition-clear").performScrollTo().performClick()
        assertEquals(listOf("clear 0"), got)
        assertNull(asked.lines[4].edit)
    }

    /** A small phone with the largest text: everything still there to read and to tap. */
    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h568dp-xhdpi", fontScale = 2f)
    fun atTheLargestTextOnASmallPhoneNothingIsLost() {
        show(estimate(worked + listOf("2 large potatoes", "1 jar tikka masala sauce")))
        compose.onNodeWithTag("nutrition-figures").assertIsDisplayed()
        compose.onNodeWithText("Partial estimate: 476 kcal · 37 g protein", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("nutrition-review").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("nutrition-details").assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        compose.onRoot().captureRoboImage(Shots.path("nutrition-card-small-large-text.png"))
        compose.onNodeWithText(NutritionText.SOURCE).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("nutrition-review").performScrollTo().performClick()
        compose.onNodeWithTag("nutrition-portions").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("nutrition-review-screen").captureRoboImage(Shots.path("nutrition-review-small-large-text.png"))
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("nutrition-line-4"))
        compose.onNodeWithTag("nutrition-line-4").assertIsDisplayed().performClick()
        val toTap =
            listOf("nutrition-exclude", "nutrition-label", "nutrition-food-search", "nutrition-grams", "nutrition-save", "nutrition-cancel")
        for (tag in toTap) {
            compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
        compose.onNodeWithTag("nutrition-grams").performScrollTo().performTextInput("300")
        // The dialog on top is the one that is drawn.
        compose.onRoot().captureRoboImage(Shots.path("nutrition-editor-small-large-text.png"))
        compose.onNodeWithTag("nutrition-save").performScrollTo().performClick()
        assertEquals(listOf("line " + LineEdit("", grams = "300")), got)
        assertEquals(1, compose.onAllNodesWithTag("nutrition-review-screen").fetchSemanticsNodes().size)
    }
}
