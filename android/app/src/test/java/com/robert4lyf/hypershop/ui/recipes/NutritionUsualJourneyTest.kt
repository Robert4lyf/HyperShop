package com.robert4lyf.hypershop.ui.recipes

import androidx.compose.ui.test.assertIsOff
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
import androidx.compose.ui.test.performTextReplacement
import androidx.navigation.compose.rememberNavController
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.robert4lyf.hypershop.core.model.ParsedBy
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.nutrition.Caveat
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.Gap
import com.robert4lyf.hypershop.core.nutrition.LineEdit
import com.robert4lyf.hypershop.core.nutrition.NutritionCalculator
import com.robert4lyf.hypershop.core.nutrition.NutritionReferenceLoader
import com.robert4lyf.hypershop.core.nutrition.Outcome
import com.robert4lyf.hypershop.core.nutrition.RecipeNutrition
import com.robert4lyf.hypershop.core.nutrition.UsualChange
import com.robert4lyf.hypershop.core.nutrition.UsualEntry
import com.robert4lyf.hypershop.core.parse.RuleParser
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.testutil.Shots
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.ui.HyperShopApp
import com.robert4lyf.hypershop.ui.Routes
import com.robert4lyf.hypershop.ui.theme.HyperShopTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Remembered ingredient corrections, the way they are used: the app itself, a saved recipe's nutrition review, a weight
 * typed and "Remember for other recipes" ticked; then another saved recipe that says the same, answered without being
 * asked; then Settings, where what is remembered is changed, forgotten and brought back. With both recipes on the
 * shopping list throughout, which must be exactly as it was at the end. No network, no key; the weights are made up.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
class NutritionUsualJourneyTest {
    @get:Rule val compose = createComposeRule()

    private val cake = "https://example.com/sponge"
    private val omelette = "https://example.com/omelette"
    private val cakeLines = listOf("4 medium eggs", "200g caster sugar", "200g self-raising flour")
    private val omeletteLines = listOf("2 medium eggs", "10g butter")
    private val calc = NutritionCalculator()

    private fun store(
        c: AppContainer,
        key: String,
        title: String,
        lines: List<String>,
        edit: Boolean = false,
    ) = runBlocking {
        val parser = RuleParser(c.catalog)
        val s = c.repository.storeRecipe(key, title, 4, UnitLocale.METRIC, "WEB", ParsedBy.RULES, null, false, lines.map(parser::parse))
        c.repository.saveToLibrary(s.recipe.id, null, edit = edit)
    }

    private fun saved(): AppContainer {
        val c = TestContainer.create()
        runBlocking {
            c.awaitReady()
            store(c, cake, "Sponge", cakeLines)
            store(c, omelette, "Omelette", omeletteLines)
            c.planner.addToList(cake)
            c.planner.addToList(omelette)
            c.repository.tick(c.repository.snapshot().liveItems.first().id)
        }
        return c
    }

    private fun estimate(
        c: AppContainer,
        key: String,
    ): RecipeNutrition =
        runBlocking {
            c.repository.nutritionSource(key)!!.let { calc.estimate(it.lines, it.locale, it.servings, it.edits, it.usual) }
        }

    private fun grams(
        n: RecipeNutrition,
        i: Int,
    ) = (n.lines[i].outcome as? Outcome.Counted)?.grams

    private fun usual(c: AppContainer) = runBlocking { c.repository.usual().entries }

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

    /** The list's own tables, and how far its revs have got. */
    private fun shopping(c: AppContainer): String =
        runBlocking {
            val l = c.repository.snapshot()
            val week = c.planner.week(c.planner.currentWeek())
            listOf(l.listRev, l.items.values.toList(), l.contributions, l.ticks, l.uses, week).toString()
        }

    private fun openCard(key: String) {
        wait("lib-$key")
        compose.onNodeWithTag("lib-$key").performClick()
        wait("recipe-detail")
        compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithTag("recipe-detail").performScrollToNode(hasTestTag("nutrition-card")) }.isSuccess
        }
    }

    @Test
    fun rememberedOnOneRecipeItAnswersAnotherAndIsChangedForgottenAndBroughtBackInSettings() {
        val c = saved()
        val before = shopping(c)
        compose.setContent { HyperShopTheme(dynamicColor = false) { HyperShopApp(c, rememberNavController()) } }
        wait("tab-${Routes.RECIPES}")
        compose.onNode(hasTestTag("tab-${Routes.RECIPES}"), useUnmergedTree = true).performClick()
        // The sponge: four medium eggs in a British recipe, and nothing says what they weigh.
        openCard(cake)
        wait("nutrition-review")
        compose.onNodeWithTag("nutrition-review").assertTextEquals("Review 1 ingredient").performClick()
        wait("nutrition-review-screen")
        compose.onNodeWithTag("nutrition-line-0").performClick()
        compose.onNodeWithTag("nutrition-grams").performScrollTo().performTextInput("232")
        compose.onNodeWithTag("nutrition-remember").performScrollTo().assertIsOff().performClick()
        compose.onNode(hasText("1 medium egg = 58 g")).assertExists()
        compose.onNodeWithTag("nutrition-save").performScrollTo().performClick()
        // Counted here as what was typed for this recipe; and one egg is remembered.
        waitText("Eggs, chicken, whole, raw · 232 g · 304 kcal · yours")
        compose.waitUntil(10_000) { usual(c).size == 1 }
        assertEquals("1 medium egg = 58 g", NutritionText.usualTitle(usual(c).single()))
        compose.onNodeWithTag("nutrition-back").performClick()
        waitGone("nutrition-review-screen")
        Espresso.pressBack()
        waitGone("recipe-detail")
        // The omelette was saved before any of that and has never been opened: its two eggs are not asked about.
        openCard(omelette)
        waitText("About ", substring = true)
        compose.onNodeWithTag("nutrition-review").assertDoesNotExist()
        compose.onRoot().captureRoboImage(Shots.path("recipe-nutrition-usual-light.png"))
        compose.onNodeWithTag("nutrition-details").performClick()
        compose.onNodeWithTag("nutrition-ingredients").performScrollTo().performClick()
        wait("nutrition-review-screen")
        waitText("Eggs, chicken, whole, raw · 116 g · 152 kcal · your usual weight")
        compose.onNodeWithTag("nutrition-line-0").performClick()
        compose.onNode(hasText("Your usual weight: 1 medium egg = 58 g. Not weighed for this recipe.")).assertExists()
        compose.onNodeWithTag("nutrition-cancel").performScrollTo().performClick()
        compose.onNodeWithTag("nutrition-back").performClick()
        waitGone("nutrition-review-screen")
        Espresso.pressBack()
        waitGone("recipe-detail")
        // Settings › Your usual foods: there it is, and 58 is made 61 for every recipe.
        compose.onNodeWithTag("open-settings").performClick()
        wait("settings")
        compose.waitUntil(
            10_000,
        ) { runCatching { compose.onNodeWithTag("settings").performScrollToNode(hasTestTag("open-usual")) }.isSuccess }
        compose.onRoot().captureRoboImage(Shots.path("settings-usual-row-light.png"))
        compose.onNodeWithTag("open-usual").performClick()
        wait("usual")
        val egg = usual(c).single()
        wait("usual-${egg.key}")
        compose.onNodeWithTag("usual-${egg.key}").performClick()
        compose.onNodeWithTag("usual-grams").performTextReplacement("61")
        compose.onNodeWithTag("usual-save").performClick()
        waitText("1 medium egg = 61 g")
        assertEquals(Exact.of(122), grams(estimate(c, omelette), 0))
        // The sponge's own 232 g is the sponge's.
        assertEquals(Exact.of(232), grams(estimate(c, cake), 0))
        // Forgotten, and brought back with Undo.
        compose.onNodeWithTag("usual-${egg.key}").performClick()
        compose.onNodeWithTag("usual-forget").performClick()
        wait("usual-none")
        assertEquals(Gap.NEEDS_WEIGHT, (estimate(c, omelette).lines[0].outcome as Outcome.Unresolved).why)
        waitText("Undo")
        compose.onNodeWithText("Undo").performClick()
        wait("usual-${egg.key}")
        assertEquals(Exact.of(122), grams(estimate(c, omelette), 0))
        // All of it forgotten: the omelette is asked again, by the table's own rules; the sponge keeps what was said of it.
        compose.onNodeWithTag("usual-list").performScrollToNode(hasTestTag("usual-forget-all"))
        compose.onNodeWithTag("usual-forget-all").performClick()
        compose.onNodeWithTag("usual-forget-all-confirm").performClick()
        wait("usual-none")
        assertTrue(usual(c).isEmpty())
        assertEquals(
            estimate(c, omelette).lines.map {
                it.outcome
            },
            runBlocking {
                c.repository.nutritionSource(omelette)!!.let { calc.estimate(it.lines, it.locale, it.servings) }
            }.lines.map { it.outcome },
        )
        val sponge = estimate(c, cake)
        assertEquals(Exact.of(232), grams(sponge, 0))
        assertEquals(setOf(Caveat.CORRECTED), (sponge.lines[0].outcome as Outcome.Counted).caveats)
        compose.onNodeWithTag("usual-back").performClick()
        wait("settings")
        // And the list, its ticks, its revs and the week's plan are exactly as they were.
        assertEquals(before, shopping(c))
        assertTrue(runBlocking { c.repository.snapshot().ticks.isNotEmpty() })
    }

    /** A screen that is behind what is kept changes nothing, and says so; what is kept is there when the app comes back. */
    @Test
    fun aScreenThatIsBehindKeepsNothingAndWhatIsKeptOutlivesTheViewModel() {
        val c = saved()
        runBlocking {
            val vm = RecipesViewModel(c)
            val first = estimate(c, cake)
            val shown = first.lines[0]
            val egg = UsualEntry.weight(shown.memory.weight!!, NutritionReferenceLoader.default.food("egg_raw")!!, "58")!!
            val edit = shown.key.let { LineEdit(it.hash, it.nth, it.of, grams = "232") }
            val said = LineSaid(first.recipe, null, edit, listOf(UsualChange(egg, null)))

            fun kept() = runBlocking { c.repository.nutritionSource(cake)!!.edits }
            // 1. Something the line does not allow (a crafted scope): nothing is kept, not even the correction.
            vm.correctNutrition(cake, said.copy(remember = listOf(UsualChange(egg.copy(size = "large"), null)))).join()
            assertTrue(usual(c).isEmpty() && kept().isEmpty)
            // 2. The recipe was edited while its line was open (six large eggs now): the line on the screen is gone.
            store(c, cake, "Sponge", listOf("6 large eggs") + cakeLines.drop(1), edit = true)
            vm.correctNutrition(cake, said).join()
            assertTrue(usual(c).isEmpty() && kept().isEmpty)
            // 3. Another line of it changed (the recipe is not the one the page showed): nothing is remembered from it.
            store(c, cake, "Sponge", cakeLines.dropLast(1) + "250g self-raising flour", edit = true)
            vm.correctNutrition(cake, said).join()
            assertTrue(usual(c).isEmpty() && kept().isEmpty)
            store(c, cake, "Sponge", cakeLines, edit = true)
            // 4. An egg was remembered elsewhere (61 g) after the page opened, where it had seen none: not written over.
            assertTrue(c.repository.rememberUsual(egg.copy(grams = "61"), null))
            vm.correctNutrition(cake, said).join()
            assertEquals(listOf("61"), usual(c).map { it.grams })
            assertTrue(kept().isEmpty)
            // 5. Something was said about the line elsewhere (240 g) after the page opened on it with nothing said.
            assertTrue(c.repository.forgetUsual(egg.copy(grams = "61")))
            vm.correctNutrition(cake, LineSaid(first.recipe, null, edit.copy(grams = "240"))).join()
            assertEquals(listOf("240"), kept().lines.map { it.grams })
            vm.correctNutrition(cake, said).join()
            assertTrue(usual(c).isEmpty())
            assertEquals(listOf("240"), kept().lines.map { it.grams })
            // As the page would show it now (240 g kept, nothing remembered): kept, both.
            vm.correctNutrition(cake, said.copy(was = edit.copy(grams = "240"))).join()
            assertEquals(listOf(egg), usual(c))
            assertEquals(listOf("232"), kept().lines.map { it.grams })
            // 6, 7. Changed on one screen, then changed and forgotten from another that still shows the old weight.
            vm.changeUsualWeight(egg, "61").join()
            vm.changeUsualWeight(egg, "70").join()
            vm.forgetUsual(egg).join()
            assertEquals(listOf(egg.copy(grams = "61")), usual(c))
            // Each of the seven said the same short thing, and nothing else was said.
            assertEquals(List(7) { UsualFoods.CHANGED }, vm.events.take(7).toList().map { it.text })
            // Two corrections at once, to two lines: both kept, whichever is written second.
            val sugar = first.lines[1].key.let { LineEdit(it.hash, it.nth, it.of, grams = "210") }
            val flour = first.lines[2].key.let { LineEdit(it.hash, it.nth, it.of, grams = "190") }
            listOf(
                vm.correctNutrition(cake, LineSaid(first.recipe, null, sugar)),
                vm.correctNutrition(cake, LineSaid(first.recipe, null, flour)),
            ).joinAll()
            assertEquals(setOf("232", "210", "190"), kept().lines.map { it.grams }.toSet())
            // A list that is behind cannot reset what it never showed.
            val list = UsualViewModel(c)
            list.forgetAll(listOf(egg)).join()
            assertEquals(listOf(egg.copy(grams = "61")), usual(c))
            assertEquals(UsualFoods.CHANGED, list.events.first().text)
            // The app closed and opened again (a new view model over the same database): it is still there, and still used.
            val again = RecipesViewModel(c)
            assertEquals(Exact.of(122), grams(estimate(c, omelette), 0))
            // Forgotten from the screen that is up to date, with its Undo.
            again.forgetUsual(egg.copy(grams = "61")).join()
            assertTrue(usual(c).isEmpty())
            val undo = again.events.first()
            assertEquals("Forgotten. Recipes go by the food table again.", undo.text)
            undo.undo!!.invoke()
            assertEquals(listOf(egg.copy(grams = "61")), usual(c))
        }
    }
}
