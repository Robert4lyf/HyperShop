package com.robert4lyf.hypershop.ui.recipes

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
 * `NutritionCalculatorTest`'s worked recipe: 1907.124 kcal and 148.7 g protein in the batch, for 4.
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
            onLine = { got += "line ${it.copy(line = "", nth = 0, of = 1)}" },
            onClear = { got += "clear ${it.nth}" },
            onPortions = { got += "portions $it" },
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
        // 1907.124 / 4 = 476.781; 148.7 / 4 = 37.175.
        compose.onNodeWithText("About 477 kcal · 37 g protein", useUnmergedTree = true).assertExists()
        assertEquals("Estimated nutrition per portion: about 477 kilocalories, about 37 grams of protein.", spoken())
        // Nothing to review: no such button, and no details until they are asked for.
        compose.onNodeWithTag("nutrition-review").assertDoesNotExist()
        compose.onNodeWithTag("nutrition-set-portions").assertDoesNotExist()
        compose.onNodeWithTag("nutrition-more").assertDoesNotExist()
        compose.onAllNodesWithText("Fat", substring = true).assertCountEquals(0)
        compose.onRoot().captureRoboImage(Shots.path("nutrition-card-light.png"))
        compose.onNodeWithTag("nutrition-details").assertHeightIsAtLeast(48.dp).performClick()
        // 34.9724 / 4, 266.3 / 4, 6.5 / 4.
        compose.onNodeWithText("About 8.7 g").assertExists()
        compose.onNodeWithText("About 67 g").assertExists()
        compose.onNodeWithText("About 1.6 g").assertExists()
        compose.onNodeWithText("The recipe serves 4").assertExists()
        compose.onNodeWithText("1 amount estimated from the recipe").assertExists()
        // Where the figures are from, and that they are an estimate.
        compose.onNodeWithText(NutritionText.SOURCE).assertExists()
        for (said in listOf("CoFID 2021", "Public Health England", "Open Government Licence", "estimate")) {
            assertTrue(said, said in NutritionText.SOURCE)
        }
        compose.onRoot().captureRoboImage(Shots.path("nutrition-card-details-light.png"))
        compose.onNodeWithTag("nutrition-details").performClick()
        compose.onNodeWithTag("nutrition-more").assertDoesNotExist()
    }

    @Test
    fun aRecipeWithGapsSaysAtLeastAndHowManyToReview() {
        show(estimate(worked + listOf("2 onions", "1 jar tikka masala sauce", "salt and pepper, to taste")))
        // The same counted figure, said as what it is: short of two ingredients.
        compose.onNodeWithText("At least 477 kcal · 37 g protein", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("nutrition-review").assertTextEquals("Review 2 ingredients").assertHeightIsAtLeast(48.dp)
        assertEquals(
            "Estimated nutrition per portion: at least 477 kilocalories, at least 37 grams of protein. 2 ingredients to review.",
            spoken(),
        )
        compose.onAllNodesWithText("About", substring = true).assertCountEquals(0)
        compose.onNodeWithTag("nutrition-details").performClick()
        compose.onNodeWithText("At least 8.7 g").assertExists()
        compose.onNodeWithText("Not counted: 1 seasoning").assertExists()
        compose.onRoot().captureRoboImage(Shots.path("nutrition-card-partial-light.png"))
    }

    @Test
    fun nothingCountedIsNotYetAndNeverNought() {
        show(estimate(listOf("2 onions", "1 jar tikka masala sauce")))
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
    fun withoutPortionsItIsTheWholeRecipeAndAsksForThem() {
        val n = estimate(worked, servings = null)
        show(n)
        compose.onNodeWithText("Nutrition for the whole recipe", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("About 1,907 kcal · 149 g protein", useUnmergedTree = true).assertExists()
        assertEquals(
            "Estimated nutrition for the whole recipe: about 1907 kilocalories, about 149 grams of protein. Portions not set.",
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
        // 1907.124 / 6 = 317.854; 148.7 / 6 = 24.78.
        compose.onNodeWithText("About 318 kcal · 25 g protein", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("nutrition-details").performClick()
        compose.onNodeWithText("You make 6 portions").assertExists()
        compose.onNodeWithTag("nutrition-ingredients").performClick()
        compose.onNodeWithTag("nutrition-portions").performClick()
        compose.onNodeWithTag("portions-clear").performClick()
        assertEquals(listOf("portions null"), got)
    }

    @Test
    fun reviewingALineGivesItsWeightItsFoodOrLeavesItOut() {
        show(estimate(worked + listOf("2 onions", "200g chickpeas", "1 jar tikka masala sauce", "salt and pepper, to taste")))
        compose.onNodeWithTag("nutrition-review").assertTextEquals("Review 3 ingredients").performClick()
        compose.onNodeWithText("To review (3)").assertExists()
        compose.onNodeWithText("Counted (4)").assertExists()
        compose.onNodeWithTag("nutrition-review-screen").captureRoboImage(Shots.path("nutrition-review-light.png"))
        val list = hasScrollToNodeAction()
        // The onions: what they weighed.
        compose.onNode(list).performScrollToNode(hasTestTag("nutrition-line-4"))
        compose.onNodeWithTag("nutrition-line-4").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNode(hasText("Needs a weight") and inEditor).assertExists()
        // It knows what they are; it doesn't know what two of them weigh.
        compose.onNodeWithTag("nutrition-food-now").assertTextEquals("Onions, raw")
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
        val asked = estimate(worked + listOf("2 onions"))
        val key: LineKey = asked.lines[4].key
        val weighed = NutritionEdits(lines = listOf(LineEdit(key.hash, key.nth, key.of, grams = "300")))
        val told = estimate(worked + listOf("2 onions"), edits = weighed)
        show(told)
        // 2012.124 / 4 = 503.031; 151.7 / 4 = 37.925.
        compose.onNodeWithText("About 503 kcal · 38 g protein", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("nutrition-review").assertDoesNotExist()
        compose.onNodeWithTag("nutrition-details").performClick()
        compose.onNodeWithTag("nutrition-ingredients").performClick()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("nutrition-line-4"))
        compose.onNodeWithText("Onions, raw · 300 g · 105 kcal · yours").assertExists()
        compose.onNodeWithTag("nutrition-line-4").performClick()
        compose.onNodeWithTag("nutrition-clear").performScrollTo().performClick()
        assertEquals(listOf("clear 0"), got)
        assertNull(asked.lines[4].edit)
    }

    /** A small phone with the largest text: everything still there to read and to tap. */
    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h568dp-xhdpi", fontScale = 2f)
    fun atTheLargestTextOnASmallPhoneNothingIsLost() {
        show(estimate(worked + listOf("2 onions", "1 jar tikka masala sauce")))
        compose.onNodeWithTag("nutrition-figures").assertIsDisplayed()
        compose.onNodeWithText("At least 477 kcal · 37 g protein", useUnmergedTree = true).assertIsDisplayed()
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
