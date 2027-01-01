package com.robert4lyf.hypershop.ui.recipes

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToNodeAction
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
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.nutrition.LineEdit
import com.robert4lyf.hypershop.core.nutrition.NutritionCalculator
import com.robert4lyf.hypershop.core.nutrition.NutritionEdits
import com.robert4lyf.hypershop.core.nutrition.NutritionReferenceLoader
import com.robert4lyf.hypershop.core.nutrition.Outcome
import com.robert4lyf.hypershop.core.nutrition.RecipeNutrition
import com.robert4lyf.hypershop.core.nutrition.Usual
import com.robert4lyf.hypershop.core.nutrition.UsualEntry
import com.robert4lyf.hypershop.core.parse.RuleParser
import com.robert4lyf.hypershop.testutil.Shots
import com.robert4lyf.hypershop.ui.theme.HyperShopTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * "Remember for other recipes" on a correction, what a line counted by something remembered says, and the list of
 * what is remembered. Every weight here is made up for the test.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
class NutritionRememberTest {
    @get:Rule val compose = createComposeRule()

    private val parser = RuleParser()
    private val calc = NutritionCalculator()
    private val ref = NutritionReferenceLoader.default

    private fun estimate(
        lines: List<String>,
        usual: Usual = Usual.NONE,
        edits: NutritionEdits = NutritionEdits.NONE,
    ) = calc.estimate(parser.parseLines(lines), UnitLocale.METRIC, 4, edits, usual)

    private fun weight(
        text: String,
        each: String,
    ): UsualEntry {
        val l = estimate(listOf(text)).lines.single()
        val food = (l.outcome as? Outcome.Counted)?.food ?: (l.outcome as Outcome.Unresolved).food!!
        return UsualEntry.weight(l.memory.weight!!, food, each)!!
    }

    private val egg = weight("2 medium eggs", "58")
    private val breast = weight("2 chicken breasts", "150")
    private val milk = UsualEntry.food(estimate(listOf("125ml milk")).lines.single().memory.food!!, ref.food("whole_milk")!!)!!

    private val got = mutableListOf<String>()
    private val actions =
        NutritionActions(
            onLine = { e, remember ->
                got += "line ${e.copy(line = "", nth = 0, of = 1)}" + remember.joinToString("") { " + ${NutritionText.usualTitle(it)}" }
            },
            onClear = { got += "clear ${it.nth}" },
            search = { ref.search(it) },
            food = { ref.food(it) },
            onUsualWeight = { e, grams -> got += "usual ${NutritionText.usualTitle(e)} -> $grams" },
            onUsualForget = { got += "forget ${NutritionText.usualTitle(it)}" },
        )

    private fun show(n: RecipeNutrition) =
        compose.setContent {
            HyperShopTheme(dynamicColor = false) {
                Column(Modifier.verticalScroll(rememberScrollState())) { NutritionCard("Cake", n, actions) }
            }
        }

    private val inEditor = hasAnyAncestor(hasTestTag("nutrition-editor"))

    /** The review, then line [i]'s own page. */
    private fun open(
        n: RecipeNutrition,
        i: Int,
    ) {
        show(n)
        val way =
            if (n.toReview.isNotEmpty()) {
                "nutrition-review"
            } else if (n.omitted.isNotEmpty()) {
                "nutrition-omitted"
            } else {
                null
            }
        if (way == null) {
            compose.onNodeWithTag("nutrition-details").performClick()
            compose.onNodeWithTag("nutrition-ingredients").performScrollTo().performClick()
        } else {
            compose.onNodeWithTag(way).performClick()
        }
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("nutrition-line-$i"))
        compose.onNodeWithTag("nutrition-line-$i").performClick()
    }

    @Test
    fun aCorrectionIsOfThisRecipeUnlessRememberIsTickedAndThenItSaysExactlyWhatIsKept() {
        open(estimate(listOf("4 medium eggs", "200g caster sugar")), 0)
        // Nothing to remember until there is something said.
        compose.onNodeWithTag("nutrition-remember").assertDoesNotExist()
        compose.onNodeWithTag("nutrition-grams").performScrollTo().performTextInput("232")
        // There now, and off: saved as it is, this is a correction of this recipe and nothing more.
        compose.onNodeWithTag("nutrition-remember").performScrollTo().assertIsOff().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("nutrition-each").assertDoesNotExist()
        compose.onNodeWithTag("nutrition-remember-preview").assertDoesNotExist()
        compose.onNodeWithTag("nutrition-save").performScrollTo().performClick()
        assertEquals(listOf("line " + LineEdit("", grams = "232")), got)
        got.clear()
        // Ticked: what one weighs is worked out from the four (232 / 4), there to be looked at, and the scope is said.
        compose.onNodeWithTag("nutrition-line-0").performClick()
        compose.onNodeWithTag("nutrition-grams").performScrollTo().performTextInput("232")
        compose.onNodeWithTag("nutrition-remember").performScrollTo().performClick().assertIsOn()
        compose.onNodeWithTag("nutrition-each").performScrollTo().assertTextContains("58")
        compose.onNode(hasText("1 medium egg = 58 g") and inEditor).assertExists()
        compose.onNode(hasText("Eggs, chicken, whole, raw · edible part · UK and metric recipes") and inEditor).assertExists()
        compose.onNode(hasText(NutritionText.USUAL_SCOPE) and inEditor).assertExists()
        // Never the recipe's total.
        compose.onNode(hasText("232 g", substring = true) and hasAnyAncestor(hasTestTag("nutrition-remember-preview"))).assertDoesNotExist()
        compose.onNodeWithTag("nutrition-remember-preview").performScrollTo()
        compose.onRoot().captureRoboImage(Shots.path("nutrition-remember-light.png"))
        // One is put right by hand: that is what is remembered; the recipe keeps the weight typed for it.
        compose.onNodeWithTag("nutrition-each").performTextReplacement("60")
        compose.onNode(hasText("1 medium egg = 60 g") and inEditor).assertExists()
        // A weight for one that cannot be one is not saved.
        compose.onNodeWithTag("nutrition-each").performTextReplacement("0")
        compose.onNodeWithTag("nutrition-problem").performScrollTo().assertTextEquals("What one weighs is out of range")
        compose.onNodeWithTag("nutrition-save").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("nutrition-each").performScrollTo().performTextReplacement("60")
        compose.onNodeWithTag("nutrition-save").performScrollTo().assertIsEnabled().performClick()
        assertEquals(listOf("line " + LineEdit("", grams = "232") + " + 1 medium egg = 60 g"), got)
    }

    @Test
    fun aFoodChosenForANameTheTableDoesNotSettleCanBeRememberedAndAWeightWithIt() {
        open(estimate(listOf("2 tbsp milk", "200g caster sugar")), 0)
        compose.onNodeWithTag("nutrition-remember").assertDoesNotExist()
        compose.onNodeWithTag("nutrition-food-whole_milk").performScrollTo().performClick()
        compose.onNodeWithTag("nutrition-remember").performScrollTo().assertIsOff().performClick()
        compose.onNode(hasText("“milk” is Milk, whole, pasteurised, average") and inEditor).assertExists()
        compose.onNode(hasText("UK and metric recipes") and inEditor).assertExists()
        // No weight was said, so none is remembered.
        compose.onNodeWithTag("nutrition-each").assertDoesNotExist()
        compose.onNodeWithTag("nutrition-save").performScrollTo().performClick()
        assertEquals(listOf("line " + LineEdit("", food = "whole_milk") + " + “milk” is Milk, whole, pasteurised, average"), got)
        got.clear()
        // Said with a weight for the two spoons: what one spoon weighs can be remembered beside it.
        compose.onNodeWithTag("nutrition-line-0").performClick()
        compose.onNodeWithTag("nutrition-food-whole_milk").performScrollTo().performClick()
        compose.onNodeWithTag("nutrition-grams").performScrollTo().performTextInput("31")
        compose.onNodeWithTag("nutrition-remember").performScrollTo().performClick()
        compose.onNodeWithTag("nutrition-each").performScrollTo().assertTextContains("15.5")
        compose.onNode(hasText("1 tbsp milk = 15.5 g") and inEditor).assertExists()
        compose.onNodeWithTag("nutrition-save").performScrollTo().performClick()
        assertEquals(
            listOf(
                "line " + LineEdit("", food = "whole_milk", grams = "31") +
                    " + “milk” is Milk, whole, pasteurised, average + 1 tbsp milk = 15.5 g",
            ),
            got,
        )
    }

    @Test
    fun whereNothingMayBeLearntThereIsNoRememberToTick() {
        val recipe =
            listOf(
                "500g chicken breast",
                "1-2 eggs",
                "2 eggs or 3 egg whites",
                "2 chicken breasts (about 300g)",
                "2 bone-in chicken thighs",
                "1 tin chickpeas",
                "230g fresh salsa",
            )
        val n = estimate(recipe)
        show(n)
        compose.onNodeWithTag("nutrition-review").performClick()
        for (i in recipe.indices) {
            compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("nutrition-line-$i"))
            compose.onNodeWithTag("nutrition-line-$i").performClick()
            compose.onNodeWithTag("nutrition-grams").performScrollTo().performTextInput("100")
            compose.onNodeWithTag("nutrition-remember").assertDoesNotExist()
            // Figures off a pack are that pack's, "not eaten" is this recipe's: neither has one either.
            compose.onNodeWithTag("nutrition-label").performScrollTo().performClick()
            compose.onNodeWithTag("nutrition-remember").assertDoesNotExist()
            compose.onNodeWithTag("nutrition-exclude").performScrollTo().performClick()
            compose.onNodeWithTag("nutrition-remember").assertDoesNotExist()
            compose.onNodeWithTag("nutrition-cancel").performScrollTo().performClick()
        }
        assertEquals(emptyList<String>(), got)
    }

    @Test
    fun whatIsLeftOutOrNotEatenOrFromALabelHasNoRememberEvenWhereTheLineWouldAllowIt() {
        // An optional line, counted after all: still a decision about this recipe.
        open(estimate(listOf("2 medium eggs (optional)", "200g caster sugar")), 0)
        compose.onNodeWithTag("nutrition-include").performScrollTo().performClick()
        compose.onNodeWithTag("nutrition-grams").performScrollTo().performTextInput("116")
        compose.onNodeWithTag("nutrition-remember").assertDoesNotExist()
        compose.onNodeWithTag("nutrition-cancel").performScrollTo().performClick()
    }

    @Test
    fun aLineCountedByWhatIsRememberedSaysWhoseItIsAndIsChangedForThisRecipeOrForAll() {
        val n = estimate(listOf("2 medium eggs", "125ml milk", "10g butter"), Usual(listOf(egg, milk)))
        open(n, 0)
        compose.onNode(hasText("Eggs, chicken, whole, raw · 116 g · 152 kcal · your usual weight") and inEditor).assertExists()
        compose.onNodeWithTag("nutrition-usual-weight").assertExists()
        compose.onNode(hasText("Your usual weight: 1 medium egg = 58 g. Not weighed for this recipe.") and inEditor).assertExists()
        compose.onRoot().captureRoboImage(Shots.path("nutrition-usual-line-light.png"))
        // For every recipe: its own small page, with the weight of one.
        compose.onNodeWithTag("nutrition-usual-change-weight").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithTag("usual-save").assertIsNotEnabled()
        compose.onNodeWithTag("usual-grams").performTextReplacement("61")
        compose.onNodeWithTag("usual-save").assertIsEnabled().performClick()
        assertEquals(listOf("usual 1 medium egg = 58 g -> 61"), got)
        got.clear()
        // For this recipe only: the weight typed here, and nothing remembered with it unless ticked.
        compose.onNodeWithTag("nutrition-grams").performScrollTo().performTextInput("130")
        compose.onNodeWithTag("nutrition-remember").performScrollTo().assertIsOff()
        compose.onNodeWithTag("nutrition-save").performScrollTo().performClick()
        assertEquals(listOf("line " + LineEdit("", grams = "130")), got)
        got.clear()
        // The milk: a food remembered for the name. It can be forgotten from here.
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("nutrition-line-1"))
        compose.onNodeWithTag("nutrition-line-1").performClick()
        compose.onNode(hasText("Your usual food: “milk” is Milk, whole, pasteurised, average.") and inEditor).assertExists()
        compose.onNodeWithTag("nutrition-usual-change-food").performClick()
        compose.onNodeWithTag("usual-grams").assertDoesNotExist()
        compose.onNodeWithTag("usual-save").assertDoesNotExist()
        compose.onNodeWithTag("usual-forget").performClick()
        assertEquals(listOf("forget “milk” is Milk, whole, pasteurised, average"), got)
    }

    @Test
    fun aLineInDoubtIsOfferedWhatIsRememberedAndNothingIsPutInUntilItIsTapped() {
        val n = estimate(listOf("2 chicken breasts (about 300g)", "200g basmati rice"), Usual(listOf(breast)))
        assertEquals(1, n.toReview.size)
        open(n, 0)
        compose.onNode(hasText("Needs a weight") and inEditor).assertExists()
        compose.onNodeWithTag("nutrition-usual-weight").assertDoesNotExist()
        compose.onNodeWithTag("nutrition-grams").performScrollTo().assertTextContains("Weight eaten, g")
        compose.onNodeWithTag(
            "nutrition-offer-weight",
        ).performScrollTo().assertTextEquals("Use your usual: 150 g each, 300 g").performClick()
        compose.onNodeWithTag("nutrition-grams").performScrollTo().assertTextContains("300")
        compose.onNodeWithTag("nutrition-offer-weight").assertDoesNotExist()
        compose.onNodeWithTag("nutrition-remember").assertDoesNotExist()
        compose.onNodeWithTag("nutrition-save").performScrollTo().performClick()
        assertEquals(listOf("line " + LineEdit("", grams = "300")), got)
    }

    /** A small phone with the largest text: the tick, the weight of one and what will be kept are all there to read and tap. */
    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h568dp-xhdpi", fontScale = 2f)
    fun atTheLargestTextOnASmallPhoneRememberIsStillThereToReadAndTap() {
        open(estimate(listOf("4 medium eggs", "200g caster sugar")), 0)
        compose.onNodeWithTag("nutrition-grams").performScrollTo().performTextInput("232")
        compose.onNodeWithTag("nutrition-remember").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithTag("nutrition-each").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        compose.onNode(hasText("1 medium egg = 58 g") and inEditor).performScrollTo().assertIsDisplayed()
        compose.onNode(hasText(NutritionText.USUAL_SCOPE) and inEditor).performScrollTo().assertIsDisplayed()
        compose.onRoot().captureRoboImage(Shots.path("nutrition-remember-small-large-text.png"))
        compose.onNodeWithTag("nutrition-save").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("line " + LineEdit("", grams = "232") + " + 1 medium egg = 58 g"), got)
    }

    private fun showList(
        entries: List<UsualEntry>?,
        dark: Boolean = false,
    ) = compose.setContent {
        HyperShopTheme(dark = dark, dynamicColor = false) {
            UsualScreen(
                entries?.let(UsualFoods::sorted),
                onChange = { e, grams -> got += "usual ${NutritionText.usualTitle(e)} -> $grams" },
                onForget = { got += "forget ${NutritionText.usualTitle(it)}" },
                onForgetAll = { got += "forget all" },
                onBack = { got += "back" },
            )
        }
    }

    @Test
    fun theListSaysExactlyWhatIsRememberedAndEachIsChangedOrForgotten() {
        showList(listOf(egg, breast, milk))
        compose.onNodeWithText("Your usual foods").assertExists()
        compose.onNodeWithText(NutritionText.USUAL_SCOPE).assertExists()
        compose.onNodeWithTag("usual-none").assertDoesNotExist()
        for (e in listOf(egg, breast, milk)) compose.onNodeWithTag("usual-${e.key}").assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("1 medium egg = 58 g").assertExists()
        compose.onNodeWithText("1 chicken breast = 150 g").assertExists()
        compose.onNodeWithText("Chicken, light meat, raw · edible part · UK and metric recipes").assertExists()
        compose.onNodeWithText("“milk” is Milk, whole, pasteurised, average").assertExists()
        compose.onRoot().captureRoboImage(Shots.path("usual-foods-light.png"))
        compose.onNodeWithTag("usual-${egg.key}").performClick()
        compose.onNodeWithTag("usual-dialog").assertExists()
        compose.onNodeWithTag("usual-save").assertIsNotEnabled()
        // A weight that cannot be one is not saved; one that can is, for the entry that was opened.
        compose.onNodeWithTag("usual-grams").performTextReplacement("0")
        compose.onNodeWithTag("usual-save").assertIsNotEnabled()
        compose.onNodeWithTag("usual-grams").performTextReplacement("61.5")
        compose.onRoot().captureRoboImage(Shots.path("usual-foods-change-light.png"))
        compose.onNodeWithTag("usual-save").assertIsEnabled().performClick()
        compose.onNodeWithTag("usual-dialog").assertDoesNotExist()
        compose.onNodeWithTag("usual-${breast.key}").performClick()
        compose.onNodeWithTag("usual-cancel").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithTag("usual-${breast.key}").performClick()
        compose.onNodeWithTag("usual-forget").assertHeightIsAtLeast(48.dp).performClick()
        // Everything: asked first, and "Keep" keeps.
        compose.onNodeWithTag("usual-list").performScrollToNode(hasTestTag("usual-forget-all"))
        compose.onNodeWithTag("usual-forget-all").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithText("Recipes go by the food table again. What you corrected in any one recipe stays.").assertExists()
        compose.onNodeWithText("Keep").performClick()
        compose.onNodeWithTag("usual-forget-all").performClick()
        compose.onNodeWithTag("usual-forget-all-confirm").performClick()
        compose.onNodeWithTag("usual-back").performClick()
        assertEquals(listOf("usual 1 medium egg = 58 g -> 61.5", "forget 1 chicken breast = 150 g", "forget all", "back"), got)
    }

    @Test
    fun withNothingRememberedTheListSaysHowSomethingComesToBe() {
        showList(emptyList())
        compose.onNodeWithTag("usual-none").assertTextContains("Nothing remembered yet", substring = true)
        compose.onNodeWithTag("usual-forget-all").assertDoesNotExist()
    }

    @Test
    fun whileItIsBeingReadTheListSaysNeitherNothingNorAnything() {
        showList(null)
        compose.onNodeWithTag("usual-none").assertDoesNotExist()
        compose.onNodeWithTag("usual-forget-all").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w320dp-h568dp-xhdpi", fontScale = 2f)
    fun atTheLargestTextOnASmallPhoneTheListAndItsPageAreAllThere() {
        val cup =
            UsualEntry.weight(
                calc.estimate(
                    parser.parseLines(listOf("1/2 cup finely chopped green onions")),
                    UnitLocale.US,
                    4,
                ).lines.single().memory.weight!!,
                ref.food("spring_onion")!!,
                "50",
            )!!
        showList(listOf(egg, cup, milk), dark = true)
        compose.onNodeWithText("1 cup chopped finely green onion = 50 g").assertExists()
        compose.onNodeWithText("Spring onions, bulbs and tops, raw · edible part · American recipes").assertExists()
        compose.onRoot().captureRoboImage(Shots.path("usual-foods-small-large-text-dark.png"))
        for (e in listOf(egg, cup, milk)) {
            compose.onNodeWithTag("usual-list").performScrollToNode(hasTestTag("usual-${e.key}"))
            compose.onNodeWithTag("usual-${e.key}").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
        compose.onNodeWithTag("usual-list").performScrollToNode(hasTestTag("usual-forget-all"))
        compose.onNodeWithTag("usual-forget-all").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("usual-list").performScrollToNode(hasTestTag("usual-${egg.key}"))
        compose.onNodeWithTag("usual-${egg.key}").performClick()
        for (tag in listOf("usual-forget", "usual-cancel", "usual-save")) {
            compose.onNodeWithTag(tag).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
        // The field is its whole self (it was squeezed flat before the page scrolled), and takes a weight.
        compose.onNodeWithTag("usual-grams").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(56.dp)
        compose.onNodeWithTag("usual-grams").performTextReplacement("61")
        compose.onNodeWithTag("usual-grams").assertTextContains("61")
        compose.onRoot().captureRoboImage(Shots.path("usual-foods-change-small-large-text-dark.png"))
    }
}
