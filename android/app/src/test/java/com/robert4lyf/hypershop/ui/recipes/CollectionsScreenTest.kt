package com.robert4lyf.hypershop.ui.recipes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.robert4lyf.hypershop.core.search.RecipeSearch
import com.robert4lyf.hypershop.testutil.Shots
import com.robert4lyf.hypershop.ui.theme.HyperShopTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private fun saved(
    id: Long,
    title: String,
) = LibraryRow(id, "r:$id", title, "https://example.com/$id", 8, 1_760_000_000_000 + id, onList = false)

private val RECIPES =
    listOf(saved(1, "Weeknight chilli"), saved(2, "Red lentil dal"), saved(3, "Chicken curry"), saved(4, "Tomato salad"))

private val COLLECTIONS =
    listOf(
        CollectionRow(1, "Batch cooking", setOf("r:1", "r:2", "r:3")),
        CollectionRow(2, "Chicken", setOf("r:3"), byRule = setOf("r:3")),
        CollectionRow(3, "Summer", setOf("r:4")),
    )

private fun editorRecipe(
    id: Long,
    title: String,
    vararg has: String,
) = EditorRecipe("r:$id", title, has.map { RecipeSearch.Ingredient(it, listOf(it)) })

private val EDITOR_RECIPES =
    listOf(
        editorRecipe(3, "Chicken curry", "chicken thighs", "onion"),
        editorRecipe(2, "Red lentil dal", "red lentils", "onion"),
        editorRecipe(4, "Tomato salad", "tomatoes"),
        editorRecipe(1, "Weeknight chilli", "beef mince", "kidney beans"),
    )

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class CollectionsScreenTest {
    @get:Rule val compose = createComposeRule()

    private val events = mutableListOf<String>()

    private val actions =
        CollectionActions(
            onChoose = { events += "choose $it" },
            onEdit = { events += "edit $it" },
            onNew = { events += "new ${it?.key}" },
            onPut = { row, c, on -> events += "put ${row.key} ${c.name} $on" },
        )

    @Test
    fun aChipShowsOneCollectionAndTappedAgainEveryRecipe() {
        val whole = RecipesUi(loaded = true, library = RECIPES, collections = COLLECTIONS)
        var ui by mutableStateOf(whole)
        compose.setContent { HyperShopTheme(dynamicColor = false) { RecipesScreen(ui, collections = actions) } }
        compose.onNodeWithTag("collection-edit").assertDoesNotExist()
        compose.onNodeWithTag("collection-1").performClick()
        ui = whole.copy(library = RECIPES.take(3), all = RECIPES, collection = COLLECTIONS[0])
        compose.onNodeWithTag("collection-1").assertIsSelected()
        compose.onNodeWithText("3 in Batch cooking").assertExists()
        compose.onRoot().captureRoboImage(Shots.path("collections-light.png"))
        compose.onNodeWithTag("collection-1").performClick()
        compose.onNodeWithContentDescription("Edit Batch cooking").performClick()
        compose.onNodeWithTag("collection-new").performScrollTo().performClick()
        assertEquals(listOf("choose 1", "choose null", "edit 1", "new null"), events)
        // Nothing in it yet: it says so, and which.
        ui = whole.copy(library = emptyList(), all = RECIPES, savedCount = 4, hasLibrary = true, collection = CollectionRow(9, "Winter"))
        compose.onNodeWithText("No recipes in Winter yet").assertExists()
    }

    @Test
    fun beforeTheFirstOneNewCollectionSitsBesideTheSortFromTenRecipes() {
        var ui by mutableStateOf(RecipesUi(loaded = true, library = RECIPES))
        compose.setContent { HyperShopTheme(dynamicColor = false) { RecipesScreen(ui, collections = actions) } }
        compose.onNodeWithTag("collections").assertDoesNotExist()
        compose.onNodeWithTag("collection-new").assertDoesNotExist()
        ui = ui.copy(savedCount = SORT_FROM)
        compose.onNodeWithTag("collection-new").performScrollTo().performClick()
        assertEquals(listOf("new null"), events)
    }

    @Test
    fun aRecipesPageSaysWhichItIsInAndChangesIt() {
        val detail = RecipeDetail(RECIPES[2], 4, listOf(null to listOf("500 g chicken thighs", "1 onion")))
        compose.setContent {
            HyperShopTheme(dynamicColor = false) {
                RecipeDetailContent(detail, onAdd = {}, collections = COLLECTIONS, onCollections = actions)
            }
        }
        compose.onNodeWithTag("recipe-detail").performScrollToNode(hasTestTag("recipe-collections"))
        compose.onNodeWithTag("in-collection-1").assertIsSelected()
        compose.onNodeWithTag("in-collection-3").performClick()
        compose.onNodeWithTag("in-collection-2").performClick()
        compose.onNodeWithTag("collection-new").performClick()
        assertEquals(listOf("put r:3 Summer true", "put r:3 Chicken false", "new r:3"), events)
        compose.onRoot().captureRoboImage(Shots.path("collections-recipe-page.png"))
    }

    private fun form(editor: CollectionEditor) =
        compose.setContent {
            HyperShopTheme(dynamicColor = false) {
                CollectionForm(
                    editor,
                    onSave = { n, r, chosen -> events += "save $n|$r|${chosen.toSortedMap()}" },
                    onDelete = { events += "delete" },
                    onChanged = { events += "changed $it" },
                )
            }
        }

    @Test
    fun theTicksFollowTheIngredientsAndOneChangedByHandStands() {
        form(CollectionEditor(null, recipes = EDITOR_RECIPES, taken = listOf("Summer")))
        compose.onNodeWithTag("collection-save").assertIsNotEnabled()
        // One already made is not offered again.
        compose.onNodeWithTag("name-Summer").assertDoesNotExist()
        compose.onNodeWithTag("name-Batch cooking").performClick()
        compose.onNodeWithTag("collection-save").assertIsEnabled()
        compose.onNodeWithTag("collection-ingredients").performTextInput("lentil, chicken")
        compose.onNodeWithTag("collection-recipe-r:3").assertIsOn()
        compose.onNodeWithText("Has chicken thighs").assertExists()
        compose.onNodeWithTag("collection-recipe-r:2").assertIsOn()
        compose.onNodeWithTag("collection-recipe-r:1").assertIsOff().performClick()
        compose.onNodeWithTag("collection-recipe-r:3").performClick()
        // Ticked and unticked again: as it was, nothing kept.
        compose.onNodeWithTag("collection-recipe-r:4").performClick()
        compose.onNodeWithTag("collection-recipe-r:4").performClick()
        compose.onNodeWithTag("collection-count").assertTextEquals("Recipes · 2 in it")
        compose.onRoot().captureRoboImage(Shots.path("collections-new.png"))
        compose.onNodeWithTag("collection-save").performClick()
        assertEquals("save Batch cooking|lentil, chicken|{r:1=true, r:3=false}", events.last())
    }

    @Test
    fun aTakenNameCannotBeSavedAndAnExistingOneCanBeDeleted() {
        form(CollectionEditor(1, "Batch cooking", chosen = mapOf("r:1" to true), recipes = EDITOR_RECIPES, taken = listOf("Summer")))
        compose.onNodeWithTag("name-Spring").assertDoesNotExist()
        compose.onNodeWithTag("collection-name").performTextReplacement("summer")
        compose.onNodeWithText("You already have a collection with this name").assertExists()
        compose.onNodeWithTag("collection-save").assertIsNotEnabled()
        // Put back as it was: nothing to ask about on the way out.
        compose.onNodeWithTag("collection-name").performTextReplacement("Batch cooking")
        assertEquals("changed false", events.last())
        compose.onNodeWithTag("collection-recipes").performScrollToNode(hasTestTag("collection-delete"))
        compose.onNodeWithTag("collection-delete").performClick()
        assertEquals("delete", events.last())
    }
}
