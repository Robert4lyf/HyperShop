package com.robert4lyf.hypershop.ui.recipes

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.model.ParsedBy
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.ui.theme.HyperShopTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The Recipes tab itself, on a real store: a collection made from a recipe's page, shown, then changed and deleted. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class CollectionsRouteTest {
    @get:Rule val compose = createComposeRule()

    private fun shows(tag: String) = compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(tag: String) = compose.waitUntil(10_000) { shows(tag) }

    private fun waitGone(tag: String) = compose.waitUntil(10_000) { !shows(tag) }

    @Test
    fun madeFromARecipesPageShownAndDeleted() {
        val c = TestContainer.create()
        runBlocking {
            c.awaitReady()
            for (t in listOf("Chilli", "Salad")) {
                val url = "https://example.com/$t"
                val lines = listOf(c.ruleParser.parse("2 onions"))
                val s = c.repository.storeRecipe(url, t, 4, UnitLocale.METRIC, "WEB", ParsedBy.RULES, null, false, lines)
                c.repository.saveToLibrary(s.recipe.id, null)
            }
        }
        val chilli = "https://example.com/Chilli"
        val salad = "https://example.com/Salad"
        compose.setContent { HyperShopTheme(dynamicColor = false) { RecipesRoute(c, SnackbarHostState(), onReview = {}) } }
        waitFor("lib-$chilli")
        compose.onNodeWithTag("lib-$chilli").performClick()
        waitFor("recipe-detail")
        compose.onNodeWithTag("recipe-detail").performScrollToNode(hasTestTag("recipe-collections"))
        compose.onNodeWithTag("collection-new").performScrollTo().performClick()
        waitFor("collection-form")
        compose.onNodeWithTag("name-Batch cooking").performClick()
        compose.onNodeWithTag("collection-save").performClick()
        waitGone("collection-form")
        val made = runBlocking { c.repository.observeCollections().first { it.isNotEmpty() } }.single()
        assertEquals("Batch cooking" to mapOf(chilli to true), made.name to made.chosen)
        // Its page, still open behind the form, says so; the tab has the chip.
        waitFor("in-collection-${made.id}")
        compose.onNodeWithTag("in-collection-${made.id}").assertIsSelected()
        waitFor("collection-${made.id}")
        compose.onNodeWithTag("collection-${made.id}").performClick()
        waitGone("lib-$salad")
        compose.onNodeWithTag("collection-edit").performClick()
        waitFor("collection-form")
        // A change, then Cancel: it asks, and keeps nothing.
        compose.onNodeWithTag("collection-recipe-$salad").performScrollTo().performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Discard").performClick()
        waitGone("collection-form")
        assertEquals(mapOf(chilli to true), runBlocking { c.repository.observeCollections().first() }.single().chosen)
        compose.onNodeWithTag("collection-edit").performClick()
        waitFor("collection-form")
        compose.onNodeWithTag("collection-recipes").performScrollToNode(hasTestTag("collection-delete"))
        compose.onNodeWithTag("collection-delete").performClick()
        waitFor("lib-$salad")
        waitGone("collections")
    }
}
