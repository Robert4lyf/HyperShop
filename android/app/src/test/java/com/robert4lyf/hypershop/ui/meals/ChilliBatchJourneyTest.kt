package com.robert4lyf.hypershop.ui.meals

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.navigation.compose.rememberNavController
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.health.HealthContract
import com.robert4lyf.hypershop.core.model.ParsedBy
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.nutrition.Coverage
import com.robert4lyf.hypershop.core.nutrition.Exact
import com.robert4lyf.hypershop.core.nutrition.MealSnapshot
import com.robert4lyf.hypershop.core.nutrition.Nutrient
import com.robert4lyf.hypershop.core.nutrition.NutritionCalculator
import com.robert4lyf.hypershop.core.parse.RuleParser
import com.robert4lyf.hypershop.data.BackupData
import com.robert4lyf.hypershop.data.MealLog
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.testutil.FakeHealthLink
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.testutil.ticking
import com.robert4lyf.hypershop.ui.HyperShopApp
import com.robert4lyf.hypershop.ui.Routes
import com.robert4lyf.hypershop.ui.theme.HyperShopTheme
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneId

/**
 * Stages 4E and 4F together, through the app itself: a recipe whose figures took a side chosen, a label, a tin's drained
 * weight and a weight of your own is eaten from a batch of four until there is none. What the batch was begun with is what
 * every portion of it holds, out of the freezer and in Health Connect too, whatever is said of the recipe afterwards; and a
 * backup brings back both the answers and the batch.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
class ChilliBatchJourneyTest {
    @get:Rule val compose = createComposeRule()

    private val key = "https://example.com/pulled-chicken-and-black-bean-chilli"
    private val title = "Pulled chicken and black bean chilli"
    private val lines =
        listOf(
            "4 boneless, skinless chicken thighs",
            "3 tbsp chipotle in adobo or 1 tsp chipotle paste",
            "350g passata",
            "400g can black beans drained but not rinsed",
            "2 tbsp sunflower oil",
            "2 onions sliced",
        )
    private val fake = FakeHealthLink()

    private fun container(): AppContainer {
        val now = LocalDate.of(2027, 1, 14).atTime(19, 5).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val c = TestContainer.create(clock = ticking(now), ready = false, health = fake)
        c.startUp()
        runBlocking { c.awaitReady() }
        return c
    }

    private fun saved(): AppContainer {
        val c = container()
        runBlocking {
            val parsed = lines.map(RuleParser(c.catalog)::parse)
            val s = c.repository.storeRecipe(key, title, 4, UnitLocale.METRIC, "WEB", ParsedBy.RULES, null, false, parsed)
            c.repository.saveToLibrary(s.recipe.id, null)
            fake.permission = true
            assertTrue(c.health.enable())
        }
        return c
    }

    private fun live(c: AppContainer) = runBlocking { c.db.dao().allMealLog() }.filter { it.deletedAt == null }.mapNotNull(MealLog::read)

    private fun left(c: AppContainer) = runBlocking { c.batches.current(key) }!!.left

    private fun frozen(c: AppContainer) = runBlocking { c.db.dao().freezer() }

    private fun estimate(c: AppContainer) =
        runBlocking {
            c.repository.nutritionSource(key)!!.let { NutritionCalculator().estimate(it.lines, it.locale, it.servings, it.edits, it.usual) }
        }

    private fun wait(tag: String) =
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    private fun gone(tag: String) =
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isEmpty() }

    private fun waitText(text: String) =
        compose.waitUntil(10_000) { compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    private fun waitFor(done: () -> Boolean) =
        compose.waitUntil(10_000) {
            compose.waitForIdle()
            done()
        }

    private fun openRecipe() {
        wait("tab-${Routes.RECIPES}")
        compose.onNode(hasTestTag("tab-${Routes.RECIPES}"), useUnmergedTree = true).performClick()
        wait("lib-$key")
        compose.onNodeWithTag("lib-$key").performClick()
        wait("recipe-detail")
    }

    private fun scrollPage(tag: String) =
        compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithTag("recipe-detail").performScrollToNode(hasTestTag(tag)) }.isSuccess
        }

    private fun toReview() {
        scrollPage("nutrition-review")
        compose.onNodeWithTag("nutrition-review").performClick()
        wait("nutrition-review-screen")
    }

    private fun line(i: Int) {
        compose.onNodeWithTag("nutrition-review-list").performScrollToNode(hasTestTag("nutrition-line-$i"))
        compose.onNodeWithTag("nutrition-line-$i").performClick()
        wait("nutrition-editor")
    }

    private fun saveLine() {
        compose.onNodeWithTag("nutrition-save").performScrollTo().performClick()
        gone("nutrition-editor")
    }

    /** "Log meal" on the recipe's page, as far as its review showing [tag]. */
    private fun logMeal(tag: String) {
        scrollPage("log-meal")
        compose.onNodeWithTag("log-meal").performClick()
        wait(tag)
    }

    private fun confirm(
        c: AppContainer,
        meals: Int,
    ) {
        wait("log-figures")
        compose.onNodeWithTag("log-confirm").assertIsEnabled().performClick()
        waitFor { live(c).size == meals }
        gone("log-meal-form")
    }

    private fun freeze(portions: Int) {
        scrollPage("freeze-recipe")
        compose.onNodeWithTag("freeze-recipe").performClick()
        wait("freezer-from-batch")
        compose.onNodeWithTag("freezer-from-batch").assertIsOn()
        compose.onNodeWithText("$portions portions").assertExists()
        compose.onNodeWithTag("freezer-save").performClick()
    }

    @Test
    fun whatWasAnsweredOfARecipeIsWhatEveryPortionOfItsBatchHolds() {
        val c = saved()
        compose.setContent { HyperShopTheme(dynamicColor = false) { HyperShopApp(c, rememberNavController()) } }
        openRecipe()

        // Three are asked: the thighs' weight, which chipotle (and its label), and what the tin holds drained.
        toReview()
        line(0)
        compose.onNodeWithTag("nutrition-grams").performScrollTo().performTextInput("400")
        saveLine()
        line(1)
        compose.onNodeWithTag("nutrition-option-1").performClick()
        gone("nutrition-editor")
        // On the page before the line is opened again, as a person would see it.
        waitText("1 tsp chipotle paste · Not a food in the table")
        line(1)
        compose.onNodeWithTag("nutrition-label").performScrollTo().performClick()
        compose.onNodeWithTag("label-portion").performScrollTo().performClick()
        compose.onNodeWithTag("label-kcal").performScrollTo().performTextInput("10")
        compose.onNodeWithTag("label-protein").performScrollTo().performTextInput("0.3")
        saveLine()
        line(3)
        compose.onNodeWithTag("nutrition-grams").performScrollTo().performTextInput("240")
        saveLine()
        compose.onNodeWithTag("nutrition-back").performClick()
        wait("recipe-detail")
        waitFor { estimate(c).toReview.isEmpty() }
        val answered = estimate(c)
        assertEquals(Coverage.COMPLETE, answered.coverage(Nutrient.ENERGY))
        val kcal = answered.perPortion!![Nutrient.ENERGY].amount.rounded(4).stripTrailingZeros().toPlainString()

        // The first portion begins a batch of four with those figures, and is shared with them.
        logMeal("batch-made")
        compose.onNodeWithTag("batch-made").assertTextContains("4")
        confirm(c, 1)
        assertEquals(Exact.of(3), left(c))
        assertEquals(kcal, live(c).single().snapshot[Nutrient.ENERGY].amount)
        waitFor { fake.held().size == 1 }

        // The tin put right since: the recipe's figures move, and no portion of this batch does.
        runBlocking {
            val edits = c.repository.nutritionSource(key)!!.edits
            val now = edits.lines.map { if (it.grams == "240") it.copy(grams = "200") else it }
            assertTrue(c.repository.setNutritionEdits(key, edits.copy(lines = now)))
        }
        assertFalse(kcal == MealSnapshot.of(estimate(c), live(c).single().snapshot.source, 0)[Nutrient.ENERGY].amount)
        logMeal("batch-this")
        compose.onNodeWithTag("batch-this").assertTextContains("3 of 4 left")
        confirm(c, 2)

        // The last two to the freezer, and back by Undo, and one of them there again.
        freeze(2)
        waitFor { left(c) == Exact.ZERO }
        logMeal("batch-this")
        compose.onNodeWithTag("log-confirm").assertIsNotEnabled()
        compose.onNodeWithTag("log-cancel").performClick()
        gone("log-meal-form")
        Espresso.pressBack()
        gone("recipe-detail")
        waitText("Undo")
        compose.onNodeWithText("Undo").performClick()
        waitFor { left(c) == Exact.of(2) && frozen(c).isEmpty() }
        compose.onNodeWithTag("lib-$key").performClick()
        wait("recipe-detail")
        scrollPage("freeze-recipe")
        compose.onNodeWithTag("freeze-recipe").performClick()
        wait("freezer-from-batch")
        compose.onNodeWithTag("freezer-portions-fewer").performClick()
        compose.onNodeWithText("1 portion").assertExists()
        compose.onNodeWithTag("freezer-save").performClick()
        waitFor { left(c) == Exact.ONE && frozen(c).size == 1 }
        val line = frozen(c).single()
        assertEquals(runBlocking { c.batches.current(key) }!!.id, line.batchId)

        // The fourth from the page, and no fifth: what there is besides is the one in the freezer.
        logMeal("batch-this")
        confirm(c, 3)
        logMeal("batch-this")
        compose.onNodeWithTag("batch-this").assertTextContains("0 of 4 left")
        compose.onNodeWithTag("log-confirm").assertIsNotEnabled()
        compose.onNodeWithTag("log-cancel").performClick()
        gone("log-meal-form")
        Espresso.pressBack()
        gone("recipe-detail")
        compose.onNodeWithTag("freezer").performClick()
        wait("log-${line.id}")
        compose.onNodeWithTag("log-${line.id}").performClick()
        wait("log-take-out")
        compose.onNodeWithTag("log-take-out").performClick()
        confirm(c, 4)
        waitFor { frozen(c).isEmpty() }

        // Four portions, each what it was when it was cooked, here and in Health Connect.
        assertEquals(List(4) { kcal }, live(c).map { it.snapshot[Nutrient.ENERGY].amount })
        waitFor { fake.held().size == 4 }
        assertEquals(setOf(Exact.parseDecimal(kcal)), fake.held().map { it.energyKcal }.toSet())
        assertEquals(live(c).map { HealthContract.clientRecordId(it.id) }.toSet(), fake.held().map { it.clientRecordId }.toSet())

        // A backup, on another phone: the answers, the batch with none left, and nothing sent for it.
        val json = Json { encodeDefaults = true }
        val file = json.encodeToString(BackupData.serializer(), runBlocking { c.repository.exportBackup() })
        val held = fake.held()
        val meals = live(c)
        val calls = fake.calls.size
        val other = container()
        assertEquals(
            emptyList<String>(),
            runBlocking { other.repository.restoreBackup(json.decodeFromString(BackupData.serializer(), file), other.epochMarker) },
        )
        assertEquals(meals, live(other))
        assertEquals(Exact.ZERO, left(other))
        assertEquals(estimate(c).perPortion!![Nutrient.ENERGY], estimate(other).perPortion!![Nutrient.ENERGY])
        val said = runBlocking { other.repository.nutritionSource(key) }!!.edits.lines
        assertEquals("1 tsp chipotle paste", said.single { it.label != null }.option)
        assertEquals(held to calls, fake.held() to fake.calls.size)
    }
}
