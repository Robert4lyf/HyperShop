package com.robert4lyf.hypershop.ui.recipes

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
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
import com.robert4lyf.hypershop.core.merge.UseProgress
import com.robert4lyf.hypershop.data.UseSummary
import com.robert4lyf.hypershop.testutil.Shots
import com.robert4lyf.hypershop.testutil.TestPhotos
import com.robert4lyf.hypershop.ui.theme.HyperShopTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

private val USES =
    RecipesUi(
        listOf(
            UseSummary(1, 1, "Weeknight chilli", "https://example.com/chilli", 4, UseProgress(6, 0, 0, 0), 3, libraryKey = "r:1"),
            UseSummary(2, 2, "Lemon drizzle cake", null, 8, UseProgress(5, 0, 0, 0), 0),
            UseSummary(3, null, "Added by hand", null, null, UseProgress(2, 0, 0, 0), 0),
        ),
        loaded = true,
        library =
            listOf(
                LibraryRow(9, "r:9", "Red lentil dal", null, 11, 1_700_000_000_000, onList = false, writtenFor = 4),
                LibraryRow(
                    1,
                    "r:1",
                    "Weeknight chilli",
                    "https://example.com/chilli",
                    14,
                    1_760_000_000_000,
                    onList = true,
                    photo = TestPhotos.dish,
                    servings = 4,
                    listCount = 1,
                    timesAdded = 3,
                    lastAddedToList = 1_760_000_000_000,
                ),
            ),
        photos = mapOf("r:1" to TestPhotos.dish),
    )

private val DETAIL =
    RecipeDetail(
        LibraryRow(9, "r:9", "Red lentil dal", null, 5, 1_700_000_000_000, onList = false),
        servings = 4,
        sections =
            listOf(
                null to listOf("200g red lentils", "1 onion, finely chopped", "2 garlic cloves", "1 tsp turmeric"),
                "For the dressing" to listOf("Juice of 1 lemon"),
            ),
    )

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class RecipesScreenTest {
    @get:Rule val compose = createComposeRule()

    private val events = mutableListOf<String>()

    /** The recipes in this shop (the tab opens on saved recipes, X.12). */
    private fun show(dark: Boolean = false) {
        compose.setContent {
            HyperShopTheme(dark = dark, dynamicColor = false) {
                RecipesScreen(USES)
            }
        }
    }

    @Test
    fun aCardHasOneStatusLineTheSiteElseWhatItServes() {
        // Step AD.5: one status line that never wraps: the source site if there is one, else "Serves N"; "last added"
        // is on the recipe's own page, not the card.
        show()
        compose.onNodeWithTag("lib-status-r:9", useUnmergedTree = true).assertTextEquals("Serves 4")
        compose.onNodeWithTag("lib-status-r:1", useUnmergedTree = true).assertTextEquals("example.com")
        compose.onAllNodesWithText("last added", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("ingredients", substring = true).assertCountEquals(0)
    }

    @Test
    fun theRecipePageSaysWhenItLastWentOnTheList() {
        val detail = DETAIL.copy(row = USES.library.first { it.key == "r:1" })
        compose.setContent { HyperShopTheme(dynamicColor = false) { RecipeDetailContent(detail, onAdd = {}) } }
        compose.onNodeWithText("last added", substring = true).assertExists()
    }

    @Test
    fun addARecipeByLinkOrByHand() {
        val got = mutableListOf<String>()
        val add = AddRecipeActions(onLink = { got += "link $it" }, onManual = { n, sv, l -> got += "manual $n $sv ${l.lines().size}" })
        var done = 0
        compose.setContent { HyperShopTheme { AddRecipeContent(add, onDone = { done++ }) } }
        compose.onNodeWithTag("add-link").performClick()
        compose.onNodeWithTag("link-field").performTextInput("https://example.com/soup")
        compose.onNodeWithTag("link-go").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("add-manual").performClick()
        compose.onNodeWithTag("manual-go").assertIsNotEnabled()
        compose.onNodeWithTag("manual-name").performTextInput("Gran's soup")
        compose.onNodeWithTag("manual-serves").performTextInput("6")
        compose.onNodeWithTag("manual-lines").performTextInput("2 onions\n1 leek")
        compose.onNodeWithTag("manual-go").performClick()
        assertEquals(listOf("link https://example.com/soup", "manual Gran's soup 6 2"), got)
        assertEquals(2, done)
    }

    @Test
    fun onTheListTheCardShowsServingsInPlaceOfAddToListAndItsMenuRemovesIt() {
        // Step AA: "Add to list" only off the list. Step AC: on it, a ticked "On your list" beside the servings.
        val got = mutableListOf<String>()
        compose.setContent {
            HyperShopTheme(dynamicColor = false) {
                RecipesScreen(
                    USES,
                    library =
                        LibraryActions(
                            onAdd = { got += "add ${it.key}" },
                            onServings = { r, n -> got += "serves ${r.key} $n" },
                            onRemoveFromList = { got += "remove ${it.key}" },
                        ),
                )
            }
        }
        val list = compose.onNodeWithTag("recipes")
        // Not on the list: Add to list.
        list.performScrollToNode(hasTestTag("lib-add-r:9"))
        compose.onNodeWithTag("lib-add-r:9").performClick()
        compose.onNodeWithTag("lib-serves-r:9").assertDoesNotExist()
        compose.onNodeWithTag("lib-on-list-r:9", useUnmergedTree = true).assertDoesNotExist()
        // On the list: "✓ On your list" (one node, read as such) and "− Serves 4 +", no Add to list.
        list.performScrollToNode(hasTestTag("lib-serves-r:1"))
        compose.onNodeWithTag("lib-on-list-r:1").assertTextEquals("On your list")
        compose.onNodeWithTag("lib-add-r:1").assertDoesNotExist()
        compose.onNodeWithTag("lib-serves-r:1").assertTextEquals("Serves 4")
        compose.onNodeWithTag("lib-serves-r:1-more").performClick()
        compose.onNodeWithTag("lib-serves-r:1-more").performClick()
        compose.onNodeWithTag("lib-serves-r:1").assertTextEquals("Serves 6")
        compose.onNodeWithContentDescription("More for Weeknight chilli").performClick()
        compose.onNodeWithTag("lib-remove-from-list-r:1").performClick()
        assertEquals(listOf("add r:9", "serves r:1 5", "serves r:1 6", "remove r:1"), got)
    }

    @Test
    fun onTheListWithoutServingsTheCardAsksForThemAndIsAsTallAsTheOthers() {
        // Its last row was as low as its text: "On your list" sat against the photo, and there was no way to scale it.
        val pasta =
            LibraryRow(
                12, "r:12", "Sausage pasta", null, 9, 1_760_000_000_001, onList = true, bookRef = "Whoogys Tome 2 · p. 56", listCount = 1,
            )
        val got = mutableListOf<String>()
        var rows by mutableStateOf(listOf(pasta) + USES.library)
        compose.setContent {
            HyperShopTheme(dynamicColor = false) {
                RecipesScreen(
                    USES.copy(library = rows),
                    library =
                        LibraryActions(
                            onSetServings = { r, n ->
                                got += "set ${r.key} $n"
                                rows = rows.map { if (it.key == r.key) it.copy(servings = n, writtenFor = n) else it }
                            },
                        ),
                )
            }
        }

        fun height(key: String) = compose.onNodeWithTag("lib-$key").getUnclippedBoundsInRoot().let { it.bottom - it.top }
        assertEquals(height("r:1"), height("r:12"))
        assertEquals(height("r:9"), height("r:12"))
        compose.onRoot().captureRoboImage(Shots.path("recipes-set-servings-light.png"))
        compose.onNodeWithTag("lib-serves-r:12-set").assertTextEquals("Set servings").performClick()
        compose.onNodeWithText("As the recipe is written. Its amounts stay the same.").assertExists()
        compose.onNodeWithTag("servings-field").performTextInput("4")
        compose.onNodeWithTag("servings-save").performClick()
        assertEquals(listOf("set r:12 4"), got)
        compose.onNodeWithTag("lib-serves-r:12").assertTextEquals("Serves 4")
        compose.onNodeWithTag("servings-field").assertDoesNotExist()
    }

    /** What has been bought for is at the top, the longest first, with "Cooked" for when it is. */
    @Test
    fun whatIsReadyToCookIsAtTheTopUntilItIsCooked() {
        val got = mutableListOf<String>()
        val stew = LibraryRow(20, "r:20", "Lamb stew", null, 9, 1L, onList = false, writtenFor = 4, readySince = 2)
        val pie = LibraryRow(21, "r:21", "Fish pie", null, 9, 1L, onList = false, writtenFor = 4, readySince = 1)
        val again = USES.library.last().copy(readySince = 3)
        var ui by mutableStateOf(USES.copy(library = listOf(USES.library.first(), stew, again, pie)))
        compose.setContent {
            HyperShopTheme(dynamicColor = false) {
                RecipesScreen(
                    ui,
                    library =
                        LibraryActions(
                            onAdd = { got += "add ${it.key}" },
                            onReady = { got += "ready ${it.key}" },
                            onCooked = { got += "cooked ${it.key}" },
                        ),
                )
            }
        }

        fun top(tag: String) = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot().top
        compose.onNodeWithText("Ready to cook · 3").assertExists()
        assertTrue(top("lib-r:21") < top("lib-r:20") && top("lib-r:20") < top("lib-r:1") && top("lib-r:1") < top("lib-r:9"))
        TestPhotos.settle(compose)
        compose.onRoot().captureRoboImage(Shots.path("recipes-ready-light.png"))
        compose.onNodeWithTag("lib-cooked-r:21").performClick()
        // Add to list is in the menu while it is ready; on the list as well, it is Cooked that is.
        compose.onNodeWithContentDescription("More for Lamb stew").performClick()
        compose.onNodeWithTag("lib-add-r:20").performClick()
        compose.onNodeWithTag("lib-serves-r:1").assertExists()
        compose.onNodeWithContentDescription("More for Weeknight chilli").performClick()
        compose.onNodeWithTag("lib-cooked-r:1").performClick()
        compose.onNodeWithContentDescription("More for Red lentil dal").performClick()
        compose.onNodeWithTag("lib-ready-r:9").performClick()
        assertEquals(listOf("cooked r:21", "add r:20", "cooked r:1", "ready r:9"), got)
        // Shut, and there is no such group while searching: best match first.
        compose.onNodeWithTag("ready-title").performClick()
        compose.onNodeWithTag("lib-r:20").assertDoesNotExist()
        compose.onNodeWithTag("lib-r:9").assertExists()
        ui = ui.copy(terms = listOf("onion"), library = listOf(stew.copy(uses = "onion")))
        compose.onNodeWithTag("ready-title").assertDoesNotExist()
        compose.onNodeWithTag("lib-status-r:20", useUnmergedTree = true).assertTextEquals("Ready to cook · uses onion")
        compose.onNodeWithTag("lib-cooked-r:20").assertExists()
    }

    @Test
    fun aRecipesPageMarksItReadyAndTheCookingViewSaysItIsCooked() {
        val got = mutableListOf<String>()
        var row by mutableStateOf(DETAIL.row)
        val actions =
            RecipeNoteActions(
                onReady = { row = it.copy(readySince = 1) },
                onCooked = { got += "cooked" },
                onCookedWhileCooking = { r, done ->
                    got += if (done) "cooked cooking" else "undo"
                    row = r.copy(readySince = if (done) null else 1)
                },
            )
        compose.setContent {
            HyperShopTheme(dynamicColor = false) { RecipeDetailContent(DETAIL.copy(row = row), onAdd = {}, notes = actions) }
        }
        compose.onNodeWithTag("detail-is-ready").assertDoesNotExist()
        compose.onNodeWithTag("detail-ready").performClick()
        compose.onNodeWithTag("detail-is-ready").assertExists()
        compose.onNodeWithTag("detail-ready").assertDoesNotExist()
        compose.onRoot().captureRoboImage(Shots.path("recipe-ready-light.png"))
        compose.onNodeWithTag("cook-recipe").performClick()
        val view = hasAnyAncestor(hasTestTag("cooking-view"))
        compose.onNode(hasScrollToNodeAction() and view).performScrollToNode(hasTestTag("cooking-cooked"))
        compose.onNodeWithTag("cooking-cooked").performClick()
        compose.onNode(hasText("✓ Cooked") and view).assertExists()
        compose.onNodeWithTag("cooking-cooked-undo").performClick()
        compose.onNodeWithTag("cooking-cooked").assertExists()
        compose.onNodeWithText("Back to recipe").performClick()
        compose.onNodeWithTag("detail-cooked").performClick()
        assertEquals(listOf("cooked cooking", "undo", "cooked"), got)
    }

    @Test
    fun whatGoesWellWithTheRecipeJustAddedIsUnderItsCard() {
        val got = mutableListOf<String>()
        val soup = LibraryRow(20, "r:20", "Thai sweet potato soup", null, 9, 1L, onList = false, writtenFor = 4)
        val dal = USES.library.first()
        val with =
            GoesWellWith(
                "r:1",
                "Weeknight chilli",
                listOf(
                    GoesWellRow(soup, "1 tin of coconut milk does both · shares coriander and spring onions"),
                    GoesWellRow(dal, "Shares coriander"),
                ),
            )
        var showing by mutableStateOf<GoesWellWith?>(with)
        compose.setContent {
            HyperShopTheme(dynamicColor = false) {
                RecipesScreen(
                    USES.copy(library = USES.library.reversed() + soup),
                    goesWell = showing,
                    onGoesWell =
                        GoesWellActions(
                            onAdd = { got += "add ${it.key}" },
                            onOpen = { got += "open ${it.key}" },
                            onClose = { showing = null },
                        ),
                )
            }
        }

        fun top(tag: String) = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot().top
        // Between the card it is about and the next.
        assertTrue(top("lib-r:1") < top("goes-well") && top("goes-well") < top("lib-r:9"))
        TestPhotos.settle(compose)
        compose.onRoot().captureRoboImage(Shots.path("recipes-goes-well-light.png"))
        compose.onNodeWithTag("goes-well-add-r:20").performClick()
        compose.onNodeWithTag("goes-well-r:9").performClick()
        assertEquals(listOf("add r:20", "open r:9"), got)
        compose.onNodeWithTag("goes-well-close").performClick()
        compose.onNodeWithTag("goes-well").assertDoesNotExist()
    }

    @Test
    fun aRecipesPageNamesWhatGoesWellWithIt() {
        val opened = mutableListOf<String>()
        val rows =
            listOf(
                GoesWellRow(USES.library.last(), "1 pot of double cream does both"),
                GoesWellRow(LibraryRow(20, "r:20", "Thai sweet potato soup", null, 9, 1L, onList = false), "Shares coriander"),
            )
        compose.setContent {
            HyperShopTheme(dynamicColor = false) {
                RecipeDetailContent(DETAIL, onAdd = {}, goesWell = rows, onOpenOther = { opened += it.key })
            }
        }
        compose.onNodeWithTag("recipe-detail").performScrollToNode(hasTestTag("goes-well-page"))
        compose.onNodeWithText("Goes well with").assertExists()
        // On the list already: said, not offered.
        compose.onNode(hasText("On your list") and hasAnyAncestor(hasTestTag("goes-well-r:1"))).assertExists()
        compose.onNodeWithTag("goes-well-r:20").performClick()
        assertEquals(listOf("r:20"), opened)
        TestPhotos.settle(compose)
        compose.onRoot().captureRoboImage(Shots.path("recipe-goes-well-light.png"))
    }

    @Test
    fun anEmptyListWithSavedRecipesSaysSo() {
        compose.setContent {
            HyperShopTheme(dynamicColor = false) { RecipesScreen(USES.copy(uses = emptyList())) }
        }
        // The recipe book (cut 1 of the review): the saved recipes, whatever is in this shop.
        compose.onNodeWithTag("lib-r:9").assertExists()
        compose.onNodeWithTag("use-1").assertDoesNotExist()
    }

    @Test
    fun thePhotoOptionNeedsAKey() {
        compose.setContent { HyperShopTheme { AddRecipeContent(AddRecipeActions(), onDone = {}, hasKey = false) } }
        compose.onNodeWithText("Needs a Claude key").assertExists()
        compose.onNodeWithTag("add-photo").performClick()
        compose.onNodeWithTag("photo-camera").assertIsNotEnabled()
        compose.onNodeWithTag("photo-pick").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Needs a Claude key").assertExists()
    }

    @Test
    fun withAKeyThePhotoButtonsWork() {
        compose.setContent { HyperShopTheme { AddRecipeContent(AddRecipeActions(), onDone = {}, start = "PHOTO") } }
        compose.onNodeWithTag("photo-camera").assertIsEnabled()
        compose.onNodeWithTag("photo-pick").assertIsEnabled()
    }

    @Test
    fun thePhotoFormStartsWithTheLastBookAndTakesAPage() {
        compose.setContent {
            HyperShopTheme(
                dynamicColor = false,
            ) { AddRecipeContent(AddRecipeActions(), onDone = {}, start = "PHOTO", lastBook = "Ottolenghi Simple") }
        }
        compose.onNodeWithTag("photo-book").assertTextContains("Ottolenghi Simple")
        compose.onNodeWithTag("photo-page").performTextInput("142")
        compose.onNodeWithTag("photo-page").assertTextContains("142")
        compose.onRoot().captureRoboImage(Shots.path("add-photo-light.png"))
    }

    @Test
    fun tapASavedRecipeToSeeItsIngredients() {
        val opened = mutableListOf<String>()
        compose.setContent {
            HyperShopTheme(dynamicColor = false) {
                RecipesScreen(USES, library = LibraryActions(onOpen = { opened += it.key }))
            }
        }
        compose.onNodeWithTag("recipes").performScrollToNode(hasTestTag("lib-r:9"))
        compose.onNodeWithTag("lib-r:9").performClick()
        assertEquals(listOf("r:9"), opened)
    }

    @Test
    fun recipeDetailShowsTheKeptMethodNumberedUnderItsHeadings() {
        val kept = DETAIL.copy(row = DETAIL.row.copy(method = listOf("Rinse the lentils.", "For the tarka:", "Fry the cumin.")))
        compose.setContent { HyperShopTheme(dynamicColor = false) { RecipeDetailContent(kept, onAdd = {}, onRemove = {}) } }
        compose.onNodeWithTag("recipe-detail").performScrollToNode(hasTestTag("method"))
        compose.onNodeWithText("Method").assertExists()
        compose.onNodeWithTag("recipe-detail").performScrollToNode(hasContentDescription("Step 2. Fry the cumin."))
        compose.onNodeWithText("For the tarka").assertExists()
        compose.onNodeWithContentDescription("Step 1. Rinse the lentils.").assertExists()
        compose.onRoot().captureRoboImage(Shots.path("recipe-method-light.png"))
        // Steps are numbered through; a heading takes no number.
        assertEquals(listOf(1, null, 2), methodLines(kept.row.method).map { it.number })
    }

    @Test
    fun recipeDetailShowsTheIngredientsUnderTheirHeadings() {
        var added = 0
        var removed = 0
        compose.setContent {
            HyperShopTheme(dynamicColor = false) { RecipeDetailContent(DETAIL, onAdd = { added++ }, onRemove = { removed++ }) }
        }
        compose.onNodeWithText("For the dressing").assertExists()
        compose.onNodeWithText("200g red lentils").assertExists()
        compose.onNodeWithTag("detail-add").performClick()
        compose.onNodeWithTag("detail-remove").performClick()
        assertEquals(1, added)
        assertEquals(1, removed)
        compose.onRoot().captureRoboImage(Shots.path("recipe-detail-light.png"))
    }

    @Test
    fun cookingViewUsesOnlySavedTextAndKeepsServingContext() {
        compose.setContent {
            HyperShopTheme(dynamicColor = false) { RecipeDetailContent(DETAIL, onAdd = {}) }
        }
        compose.onNodeWithTag("cook-recipe").performClick()
        compose.onNodeWithText("Ingredients as saved").assertExists()
        compose.onNode(hasText("200g red lentils") and hasAnyAncestor(hasTestTag("cooking-view"))).assertExists()
        compose.onNodeWithTag("cooking-view").captureRoboImage(Shots.path("cooking-view-light.png"))
        compose.onNodeWithText("Back to recipe").performClick()
        compose.onNodeWithTag("cooking-view").assertDoesNotExist()
    }

    @Test
    fun cookingViewShowsTheAmountsForTheSizeShoppedFor() {
        val row = DETAIL.row.copy(cookingFor = 8, method = listOf("Add 500ml water and simmer for 25 minutes."))
        val sections = listOf(null to DETAIL.sections[0].second + "2 tbsp oil, for frying") + DETAIL.sections[1]
        compose.setContent {
            HyperShopTheme(dynamicColor = false) { RecipeDetailContent(DETAIL.copy(row = row, sections = sections), onAdd = {}) }
        }
        compose.onNodeWithTag("cook-recipe").performClick()
        val view = hasAnyAncestor(hasTestTag("cooking-view"))
        compose.onNode(hasText("Cooking for 8", substring = true) and view).assertExists()
        for (line in listOf("Ingredients for 8", "400g red lentils", "2 onions, finely chopped", "4 garlic cloves", "2 tsp turmeric")) {
            compose.onNode(hasText(line) and view).assertExists()
        }
        // The list doesn't scale it either: it says it is still the recipe's amount. So do the steps.
        compose.onNode(hasText("2 tbsp oil, for frying") and hasText("As written, for 4") and view).assertExists()
        compose.onNodeWithTag("cooking-view").captureRoboImage(Shots.path("cooking-view-scaled-light.png"))
        compose.onNode(hasScrollToNodeAction() and view).performScrollToNode(hasTestTag("method-note"))
        compose.onNodeWithTag("method-note").assertTextContains("for 4", substring = true)
        // Back to the recipe's own size: its own words, and nothing to explain.
        repeat(4) { compose.onNodeWithTag("cooking-for-fewer").performClick() }
        compose.onNodeWithTag("method-note").assertDoesNotExist()
        compose.onNode(hasScrollToNodeAction() and view).performScrollToNode(hasText("Ingredients as saved"))
        compose.onNode(hasText("200g red lentils") and view).assertExists()
        compose.onNode(hasText("As written, for 4") and view).assertDoesNotExist()
    }

    @Test
    fun aRecipePutsItsPortionsInTheFreezerFromItsPageAndAfterCooking() {
        val today = LocalDate.of(2026, 12, 25)
        val row = DETAIL.row.copy(cookingFor = 8, frozen = 3, frozenOn = LocalDate.of(2026, 12, 4))
        val put = mutableListOf<String>()
        val notes = RecipeNoteActions(onFreeze = { r, n, on, from -> put += "${r.key} $n $on${from?.let { " of ${it.id}" }.orEmpty()}" })
        var detail by mutableStateOf(DETAIL.copy(row = row))
        compose.setContent {
            HyperShopTheme(dynamicColor = false) { RecipeDetailContent(detail, onAdd = {}, notes = notes, today = today) }
        }
        compose.onNodeWithTag("in-the-freezer").assertExists()
        compose.onNodeWithText("3 portions in the freezer · Frozen 4 Dec · 3 weeks ago").assertExists()
        compose.onRoot().captureRoboImage(Shots.path("recipe-in-freezer-light.png"))
        detail = detail.copy(row = row.copy(frozenSince = true))
        compose.onNodeWithText("3 portions in the freezer · Oldest frozen 4 Dec · 3 weeks ago").assertExists()
        // Eight shopped for, a recipe for four: four to put away.
        compose.onNodeWithTag("freeze-recipe").performClick()
        compose.onNodeWithTag("freezer-save").performClick()
        // Two more cooked than that, from the cooking view.
        compose.onNodeWithTag("cook-recipe").performClick()
        repeat(2) { compose.onNodeWithTag("cooking-for-more").performClick() }
        compose.onNode(hasScrollToNodeAction() and hasAnyAncestor(hasTestTag("cooking-view")))
            .performScrollToNode(hasTestTag("cooking-freeze"))
        compose.onNodeWithTag("cooking-freeze").performClick()
        compose.onNodeWithTag("freezer-save").performClick()
        assertEquals(listOf("r:9 4 $today", "r:9 6 $today"), put)
    }

    @Test
    fun theCardSaysWhatIsInTheFreezerAndTheTabOpensIt() {
        val row = DETAIL.row.copy(url = "https://www.bbcgoodfood.com/recipes/dal", frozen = 3)
        assertEquals("3 in the freezer · bbcgoodfood.com", statusLine(row))
        assertEquals("bbcgoodfood.com", statusLine(row.copy(frozen = 0)))
        assertEquals("Uses 2 of 2", statusLine(row.copy(uses = "2 of 2")))
        var opened = 0
        compose.setContent {
            HyperShopTheme(dynamicColor = false) {
                val ui = RecipesUi(loaded = true, library = listOf(row), savedCount = 1)
                RecipesScreen(ui, library = LibraryActions(onFreezer = { opened++ }))
            }
        }
        compose.onNodeWithText("3 in the freezer · bbcgoodfood.com").assertExists()
        compose.onNodeWithTag("freezer").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun cookingViewHasNoSizeToChangeWhenTheRecipeDoesNotSayWhatItServes() {
        compose.setContent { HyperShopTheme(dynamicColor = false) { RecipeDetailContent(DETAIL.copy(servings = null), onAdd = {}) } }
        compose.onNodeWithTag("cook-recipe").performClick()
        compose.onNodeWithTag("cooking-for").assertDoesNotExist()
        compose.onNode(hasText("200g red lentils") and hasAnyAncestor(hasTestTag("cooking-view"))).assertExists()
    }

    @Test
    fun cookingViewOffersTheOriginalOnlyWithALink() {
        // Step Z: no paragraph about what the view holds; no link and no book, and it invents nothing.
        var detail by mutableStateOf(DETAIL)
        compose.setContent { HyperShopTheme(dynamicColor = false) { RecipeDetailContent(detail, onAdd = {}) } }
        compose.onNodeWithTag("cook-recipe").performClick()
        compose.onNodeWithTag("cooking-scope").assertDoesNotExist()
        compose.onNodeWithTag("cooking-original").assertDoesNotExist()
        compose.onNodeWithText("Back to recipe").performClick()
        // From a book: where the method is.
        detail = DETAIL.copy(row = DETAIL.row.copy(bookRef = "Ottolenghi Simple · p. 142"))
        compose.onNodeWithTag("cook-recipe").performClick()
        compose.onNodeWithTag("cooking-original").assertDoesNotExist()
        compose.onNodeWithText("Back to recipe").performClick()
        // From a page: the original is one tap away.
        detail = DETAIL.copy(row = DETAIL.row.copy(url = "https://recipes.example/dal"))
        compose.onNodeWithTag("cook-recipe").performClick()
        compose.onNodeWithTag("cooking-original").assertExists()
        compose.onNodeWithTag("cooking-view").captureRoboImage(Shots.path("cooking-view-link-light.png"))
    }

    @Test
    fun recordAddSheet() {
        compose.setContent {
            HyperShopTheme { AddRecipeContent(AddRecipeActions(), onDone = {}) }
        }
        compose.onRoot().captureRoboImage(Shots.path("add-recipe-light.png"))
    }

    @Test
    fun theTabIsTheRecipeBookAndSaysWhatIsOnTheList() {
        val ui by mutableStateOf(USES.copy(uses = USES.uses.take(1)))
        compose.setContent { HyperShopTheme(dynamicColor = false) { RecipesScreen(ui) } }
        // The recipe book (X.12, cut 1 of the review): this shop's recipes are on the Shopping tab's recipe view.
        compose.onNodeWithTag("lib-r:9").assertExists()
        compose.onNodeWithTag("use-1").assertDoesNotExist()
        // On the list: its servings, changed in place (AA.1).
        compose.onNodeWithTag("lib-serves-r:1").assertExists()
        TestPhotos.settle(compose)
        compose.onRoot().captureRoboImage(Shots.path("recipes-library-light.png"))
    }

    @Test
    fun aRecipeOnTheListShowsItsInStockLines() {
        var edited = 0
        val detail =
            UseDetail(
                USES.uses.first(),
                writtenFor = 6,
                sections =
                    listOf(
                        null to
                            listOf(
                                UseLine("500g beef mince"),
                                UseLine("2 onions"),
                                UseLine("Salt and pepper", partInStock = listOf("salt")),
                                UseLine("1 tsp cumin", inStock = true),
                            ),
                        "To serve" to listOf(UseLine("Soured cream", inStock = true)),
                    ),
            )
        compose.setContent {
            HyperShopTheme(dynamicColor = false) { UseDetailContent(detail, onEdit = { edited++ }, onRemove = {}, photo = TestPhotos.dish) }
        }
        compose.onNodeWithText("Serves 4 (written for 6)", substring = true).assertExists()
        compose.onAllNodesWithText("At home").assertCountEquals(2)
        // Read as two things, one of them there: which.
        compose.onNodeWithText("At home: salt").assertExists()
        compose.onNodeWithTag("use-detail-edit").performClick()
        assertEquals(1, edited)
        compose.onNodeWithTag("use-photo").assertExists()
        TestPhotos.settle(compose)
        compose.onRoot().captureRoboImage(Shots.path("use-detail-light.png"))
    }

    @Test
    fun recordLight() {
        show()
        TestPhotos.settle(compose)
        compose.onRoot().captureRoboImage(Shots.path("recipes-light.png"))
    }

    @Test
    fun recordDark() {
        show(dark = true)
        TestPhotos.settle(compose)
        compose.onRoot().captureRoboImage(Shots.path("recipes-dark.png"))
    }

    @Test
    fun everyCardIsTheSameCompactRowWithASquareThumbnail() {
        // Step AD.5: no full-width photo band on any card: the chilli's photo is cropped into the same 48 dp square as
        // the dal's art, beside the title.
        show()

        fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()
        for (key in listOf("r:1", "r:9")) {
            compose.onNodeWithTag("lib-band-$key", useUnmergedTree = true).assertDoesNotExist()
            val thumb = bounds("lib-thumb-$key")
            assertEquals(48f, (thumb.right - thumb.left).value, 1f)
            assertEquals(48f, (thumb.bottom - thumb.top).value, 1f)
            assertTrue(bounds("lib-title-$key").left > thumb.right)
        }
        val chilli = bounds("lib-r:1")
        val dal = bounds("lib-r:9")
        // Both cards the same shape: on the list or not, about one height.
        assertEquals((dal.bottom - dal.top).value, (chilli.bottom - chilli.top).value, 8f)
    }

    @Test
    fun notesTypedAndLeftWithoutSaveAreKeptButNotAfterCancel() {
        var open by mutableStateOf(true)
        val got = mutableListOf<String>()
        compose.setContent {
            HyperShopTheme(dynamicColor = false) { if (open) CookingNotes("Simmer", onSave = { got += it }) }
        }
        compose.onNodeWithTag("cooking-notes").performTextReplacement("Simmer, then rest it")
        compose.onNodeWithText("Cancel").performClick()
        open = false
        compose.waitForIdle()
        assertEquals(emptyList<String>(), got)
        open = true
        compose.onNodeWithTag("cooking-notes").performTextReplacement("Simmer, then rest it")
        // Swiped down, or Add to list tapped.
        open = false
        compose.waitForIdle()
        assertEquals(listOf("Simmer, then rest it"), got)
    }

    @Test
    fun theRecipeSheetTakesStarsNotesAndAPhoto() {
        val photo =
            java.io.File.createTempFile("dal", ".jpg").apply {
                val b = android.graphics.Bitmap.createBitmap(640, 360, android.graphics.Bitmap.Config.ARGB_8888)
                b.eraseColor(android.graphics.Color.rgb(210, 120, 40))
                outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
            }
        var row by mutableStateOf(DETAIL.row.copy(url = "https://example.com/dal", rating = 4, notes = "Simmer 10 min longer"))
        val got = mutableListOf<String>()
        val actions =
            RecipeNoteActions(
                onRate = { _, n -> got += "rate $n" },
                onNotes = { _, t -> got += "notes $t" },
                onChoosePhoto = { got += "choose" },
                onPagePhoto = { got += "page" },
                onRemovePhoto = { got += "remove" },
            )
        compose.setContent {
            HyperShopTheme(
                dynamicColor = false,
            ) { RecipeDetailContent(DETAIL.copy(row = row), onAdd = {}, notes = actions) }
        }
        // The rating is one choice of five, read as such.
        compose.onNodeWithTag("rating").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "4 of 5 stars"))
        compose.onNodeWithTag("rate-2").performClick()
        // Notes are saved on Save (or on leaving the page).
        compose.onNodeWithText("Simmer 10 min longer").assertExists()
        compose.onNodeWithTag("cooking-notes-save").assertDoesNotExist()
        compose.onNodeWithTag("cooking-notes").performTextReplacement("Simmer 10 min longer. Half the chilli.")
        compose.onNodeWithTag("cooking-notes-save").performClick()
        // No photo yet, and the recipe has a page: its photo can be fetched, or one chosen.
        compose.onNodeWithTag("photo-page").performClick()
        compose.onNodeWithTag("photo-choose").performClick()
        compose.onNodeWithTag("photo-remove").assertDoesNotExist()
        assertEquals(listOf("rate 2", "notes Simmer 10 min longer. Half the chilli.", "page", "choose"), got)
        // With a photo: it heads the sheet, and can be removed or changed.
        row = row.copy(photo = photo.path)
        compose.waitForIdle()
        compose.onNodeWithTag("recipe-photo").assertExists()
        compose.onNodeWithTag("photo-page").assertDoesNotExist()
        compose.onNodeWithText("Change photo", substring = true).assertExists()
        compose.onNodeWithTag("photo-remove").performScrollTo().performClick()
        assertEquals("remove", got.last())
        // The photo is read off the main thread: let it arrive before the picture is taken.
        Thread.sleep(500)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage(Shots.path("recipe-notes-light.png"))
    }

    @Test
    fun aRatingIsOnTheRecipesPageNotItsCard() {
        // Step AD.5: the card's one status line is the site or the servings; the stars are on the recipe's page.
        val rated = USES.copy(library = USES.library.map { if (it.key == "r:9") it.copy(rating = 5) else it })
        compose.setContent { HyperShopTheme(dynamicColor = false) { RecipesScreen(rated) } }
        compose.onAllNodesWithText("★ 5/5", substring = true).assertCountEquals(0)
        compose.onNodeWithTag("lib-status-r:9", useUnmergedTree = true).assertTextEquals("Serves 4")
    }

    @Test
    fun sortAndTheHighlyRatedChipWaitForTenRecipesAndSayWhenNothingIsRatedSo() {
        val got = mutableListOf<String>()
        // Step Z: with fewer than ten saved recipes, no sort and no filter.
        var ui by mutableStateOf(USES)
        compose.setContent {
            HyperShopTheme(dynamicColor = false) {
                RecipesScreen(
                    ui,
                    library = LibraryActions(onSort = { got += "sort ${it.name}" }, onHighlyRated = { got += "rated $it" }),
                )
            }
        }
        compose.onNodeWithTag("library-sort").assertDoesNotExist()
        compose.onNodeWithTag("filter-highly-rated").assertDoesNotExist()
        ui = USES.copy(savedCount = SORT_FROM)
        compose.waitForIdle()
        compose.onNodeWithTag("library-sort").performClick()
        compose.onNodeWithTag("sort-RATING").performClick()
        compose.onNodeWithTag("filter-highly-rated").performClick()
        assertEquals(listOf("sort RATING", "rated true"), got)
        ui = USES.copy(library = emptyList(), highlyRated = true)
        compose.waitForIdle()
        compose.onNodeWithText("No recipes rated 4★ or 5★ yet").assertExists()
    }

    @Test
    fun pickForMeShowsFromTwoSavedRecipes() {
        var rolled = 0
        var ui by mutableStateOf(USES)
        compose.setContent {
            HyperShopTheme(dynamicColor = false) { RecipesScreen(ui, library = LibraryActions(onRoll = { rolled++ })) }
        }
        compose.onNodeWithContentDescription("Pick a recipe for me").performClick()
        assertEquals(1, rolled)
        // One recipe: nothing to pick between.
        ui = USES.copy(library = USES.library.take(1), savedCount = 1)
        compose.onNodeWithTag("dice").assertDoesNotExist()
    }

    @Test
    fun theDiceOffersARecipeWithNoAndYes() {
        val row = USES.library.first().copy(rating = 4, notes = "Half the chilli")
        val yes = mutableListOf<LibraryRow>()
        var no = 0
        compose.setContent {
            HyperShopTheme(dynamicColor = false) {
                DiceContent(row, passedAny = false, onYes = { yes += it }, onNo = { no++ }, onStartAgain = {})
            }
        }
        compose.onNodeWithTag("dice-title").assertTextEquals("Red lentil dal")
        compose.onNodeWithTag("dice-facts").assertTextEquals("Serves 4 · 4★ · never added")
        compose.onNodeWithTag("dice-facts").assert(hasContentDescription("Serves 4, rated 4 out of 5, never added"))
        compose.onNodeWithText("Your notes: Half the chilli").assertExists()
        compose.onRoot().captureRoboImage(Shots.path("recipe-dice-light.png"))
        compose.onNodeWithTag("dice-no").performClick()
        compose.onNodeWithTag("dice-yes").performClick()
        assertEquals(1, no)
        assertEquals(listOf(row), yes)
    }

    @Test
    fun onAShortScreenThePictureGivesWayAndTheButtonsStayInView() {
        // From the phone: a title and a facts line of two lines each pushed "No" and "Yes" under the screen's edge.
        val row =
            USES.library.first().copy(
                title = "Sriracha tofu with shaved broccoli and edamame",
                url = "https://www.nourishmagazine.co.uk/recipes/sriracha-tofu",
                rating = 4,
                lastAddedToList = 1_763_510_400_000,
                notes = "Double the sauce",
            )
        compose.setContent {
            HyperShopTheme(dynamicColor = false) {
                Box(Modifier.height(SHORT).testTag("short")) {
                    DiceContent(row, passedAny = false, onYes = {}, onNo = {}, onStartAgain = {})
                }
            }
        }
        val bottom = compose.onNodeWithTag("short").getUnclippedBoundsInRoot().bottom
        for (tag in listOf("dice-yes", "dice-no")) {
            val b = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            assertTrue("$tag ends at ${b.bottom}, the space at $bottom", b.bottom <= bottom)
        }
        val art = compose.onNodeWithTag("dice-art").getUnclippedBoundsInRoot()
        assertTrue("the picture kept 16:9", art.bottom - art.top < (art.right - art.left) * 9 / 16)
        compose.onRoot().captureRoboImage(Shots.path("recipe-dice-short-light.png"))
    }

    @Test
    fun theDiceSaysWhenThereIsNothingLeftToOffer() {
        var again = 0
        var passedAny by mutableStateOf(true)
        compose.setContent {
            HyperShopTheme(dynamicColor = false) {
                DiceContent(null, passedAny = passedAny, onYes = {}, onNo = {}, onStartAgain = { again++ })
            }
        }
        compose.onNodeWithText("That's every recipe").assertExists()
        compose.onNodeWithTag("dice-again").performClick()
        assertEquals(1, again)
        // Nothing said no to: every recipe shown is on the list already.
        passedAny = false
        compose.onNodeWithText("Every recipe shown is on your list or ready to cook.").assertExists()
        compose.onNodeWithTag("dice-again").assertDoesNotExist()
    }
}

/** A short phone's sheet with large text: less height than the dice's picture, title, facts and buttons want. */
private val SHORT = 420.dp
