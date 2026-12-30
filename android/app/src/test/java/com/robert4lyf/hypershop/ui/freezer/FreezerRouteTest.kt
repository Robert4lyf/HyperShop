package com.robert4lyf.hypershop.ui.freezer

import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.model.ParsedBy
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.data.FrozenFood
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

/** The freezer through the app's own navigation, on a real store: from a recipe's page, then its own screen, and Undo. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class FreezerRouteTest {
    @get:Rule val compose = createComposeRule()

    private fun waitFor(
        what: String,
        there: Boolean = true,
        matcher: androidx.compose.ui.test.SemanticsMatcher = hasTestTag(what),
    ) {
        val end = System.currentTimeMillis() + 10_000
        while (compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() != there) {
            check(System.currentTimeMillis() < end) { "\"$what\" ${if (there) "never appeared" else "never went"}" }
            compose.waitForIdle()
            Thread.sleep(20)
        }
    }

    private fun waitForText(t: String) = waitFor(t, matcher = hasText(t, substring = true))

    @Test
    fun fromARecipesPageToTheFreezerAndOutAgain() {
        val c = TestContainer.create()
        val key = "https://example.com/chilli"
        runBlocking {
            c.awaitReady()
            val lines = listOf(c.ruleParser.parse("2 onions"))
            val s = c.repository.storeRecipe(key, "Chilli", 4, UnitLocale.METRIC, "WEB", ParsedBy.RULES, null, false, lines)
            c.repository.saveToLibrary(s.recipe.id, null)
        }

        fun frozen(want: (List<FrozenFood>) -> Boolean) = runBlocking { c.repository.observeFreezer().first(want) }

        lateinit var nav: androidx.navigation.NavHostController
        compose.setContent {
            nav = rememberNavController()
            HyperShopTheme(dynamicColor = false) { HyperShopApp(c, nav) }
        }
        // Where to open is read off the main thread, which being idle doesn't wait for; there is nowhere to go before it.
        waitFor("add-item")
        compose.runOnUiThread { nav.navigate(Routes.RECIPES) }
        waitFor("lib-$key")
        compose.onNodeWithTag("lib-$key").performClick()
        waitFor("recipe-detail")
        compose.onNodeWithTag("recipe-detail").performScrollToNode(hasTestTag("freeze-recipe"))
        compose.onNodeWithTag("freeze-recipe").performClick()
        waitFor("freezer-form")
        compose.onNodeWithTag("freezer-save").performClick()
        // The recipe's page says so, and so does its card.
        waitFor("in-the-freezer")
        val chilli = frozen { it.isNotEmpty() }.single()
        assertEquals(listOf("Chilli", 4, c.today(), key), listOf(chilli.name, chilli.portions, chilli.frozenOn, chilli.libraryKey))
        compose.runOnUiThread { nav.navigate(Routes.FREEZER) }
        waitFor("frozen-${chilli.id}")

        // Its message is still up, and is clear of the + button.
        waitFor("snackbar")
        val message = compose.onNode(hasText("4 portions of Chilli in the freezer"), useUnmergedTree = true)
        val add = compose.onNodeWithTag("freezer-add").fetchSemanticsNode().boundsInRoot
        assertTrue(message.fetchSemanticsNode().boundsInRoot.bottom <= add.top)

        // Something typed, and the last of it taken out, then Undo.
        compose.onNodeWithTag("freezer-add").performClick()
        waitFor("freezer-form")
        compose.onNodeWithTag("freezer-name").performTextInput("Stock")
        compose.onNodeWithTag("freezer-save").performClick()
        val stock = frozen { it.size == 2 }.single { it.libraryKey == null }
        waitFor("frozen-${stock.id}")
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("portions-${stock.id}"))
        compose.onNodeWithTag("portions-${stock.id}-fewer").performClick()
        waitForText("Took out the last of Stock")
        waitFor("frozen-${stock.id}", there = false)
        compose.onNodeWithText("Undo").performClick()
        waitFor("frozen-${stock.id}")
        assertEquals(listOf(stock), frozen { it.size == 2 }.filter { it.libraryKey == null })

        // Back to Recipes, where the card counts them.
        compose.onNodeWithTag("freezer-back").performClick()
        waitForText("4 in the freezer")
    }

    @Test
    fun aSavedRecipesTitleTypedIsThatRecipe() {
        val c = TestContainer.create()
        val key = "https://example.com/dal"
        runBlocking {
            c.awaitReady()
            val lines = listOf(c.ruleParser.parse("200 g red lentils"))
            val s = c.repository.storeRecipe(key, "Red lentil dal", 4, UnitLocale.METRIC, "WEB", ParsedBy.RULES, null, false, lines)
            c.repository.saveToLibrary(s.recipe.id, null)
        }
        val vm = FreezerViewModel(c)
        vm.put("red lentil DAL", 2, c.today())
        val end = System.currentTimeMillis() + 10_000
        var got = emptyList<FrozenFood>()
        while (got.isEmpty() && System.currentTimeMillis() < end) {
            compose.waitForIdle()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            got = runBlocking { c.repository.observeFreezer().first() }
        }
        assertEquals("Red lentil dal" to key, got.single().let { it.name to it.libraryKey })
    }
}
