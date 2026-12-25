package com.robert4lyf.hypershop.ui.recipes

import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.model.ParsedBy
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.testutil.await
import com.robert4lyf.hypershop.testutil.awaitTrue
import com.robert4lyf.hypershop.ui.common.UiMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

/** Collections on the Recipes tab: made by hand or by ingredient, shown, changed from a recipe's page, deleted. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class CollectionsViewModelTest {
    private lateinit var c: AppContainer
    private lateinit var vm: RecipesViewModel
    private val collectors = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val messages = CopyOnWriteArrayList<UiMessage>()

    @Before
    fun up() {
        c = TestContainer.create()
        runBlocking { c.awaitReady() }
        save("Chicken curry", "500 g chicken thighs", "1 onion")
        save("Mushroom risotto", "1 l chicken stock", "300 g mushrooms")
        save("Bean chilli", "2 tins kidney beans", "1 onion")
        vm = RecipesViewModel(c)
        collectors.launch { vm.ui.collect {} }
        collectors.launch { vm.events.collect { messages += it } }
        await(vm.ui) { it.library.size == 3 }
    }

    @After
    fun down() {
        collectors.cancel()
        vm.viewModelScope.cancel()
        Thread.sleep(100)
    }

    private fun save(
        title: String,
        vararg lines: String,
    ) = runBlocking {
        val url = "https://example.com/${title.lowercase().replace(' ', '-')}"
        val s =
            c.repository.storeRecipe(
                url, title, 4, UnitLocale.METRIC, "WEB", ParsedBy.RULES, null, false, lines.map { c.ruleParser.parse(it) },
            )
        c.repository.saveToLibrary(s.recipe.id, null)
    }

    private fun row(title: String) = vm.ui.value.all.single { it.title == title }

    private fun titles(ui: RecipesUi) = ui.library.map { it.title }.toSet()

    @Test
    fun byIngredientItFillsItselfWithLaterRecipesTooAndAChoiceByHandStands() {
        vm.newCollection()
        await(vm.collectionEditor) { it != null }
        // Tapped twice: saved once, and nothing said about its name being taken.
        vm.saveCollection("Chicken", "chicken", emptyMap())
        vm.saveCollection("Chicken", "chicken", emptyMap())
        await(vm.collectionEditor) { it == null }
        val chicken = await(vm.ui) { it.collections.size == 1 }.collections.single()
        // The risotto is on chicken stock: not a chicken recipe.
        assertEquals(setOf(row("Chicken curry").key), chicken.recipes)
        vm.showCollection(chicken.id)
        assertEquals(setOf("Chicken curry"), titles(await(vm.ui) { it.collection != null }))
        // A recipe saved later joins by itself.
        save("Roast chicken", "1 whole chicken")
        assertEquals(setOf("Chicken curry", "Roast chicken"), titles(await(vm.ui) { it.library.size == 2 }))
        // Kept out from its page, then put back: back to what its ingredients say, nothing kept by hand.
        vm.putInCollection(row("Roast chicken"), vm.ui.value.collections.single(), false)
        await(vm.ui) { titles(it) == setOf("Chicken curry") }
        vm.putInCollection(row("Roast chicken"), vm.ui.value.collections.single(), true)
        await(vm.ui) { it.library.size == 2 }
        assertEquals(emptyList<Any>(), runBlocking { c.repository.exportBackup().collectionRecipes })
        assertEquals(emptyList<UiMessage>(), messages.toList())
        // Every recipe again.
        vm.showCollection(null)
        await(vm.ui) { it.library.size == 4 && it.collection == null }
    }

    @Test
    fun aCollectionMadeFromARecipesPageStartsWithItAndSearchAndTheDiceStayInside() {
        vm.newCollection(row("Bean chilli"))
        val e = await(vm.collectionEditor) { it != null }!!
        assertEquals("Bean chilli", e.recipes.first().title)
        assertEquals(3, e.recipes.size)
        vm.saveCollection("Batch cooking", "", e.chosen)
        val batch = await(vm.ui) { it.collections.size == 1 }.collections.single()
        assertEquals(setOf(row("Bean chilli").key), batch.recipes)
        vm.showCollection(batch.id)
        await(vm.ui) { titles(it) == setOf("Bean chilli") }
        // Both the curry and the chilli have onions; only one is in the collection.
        vm.onSearchText("onion")
        Snapshot.sendApplyNotifications()
        await(vm.ui) { it.terms == listOf("onion") && titles(it) == setOf("Bean chilli") }
        vm.clearSearch()
        Snapshot.sendApplyNotifications()
        await(vm.ui) { it.terms.isEmpty() }
        vm.rollDice()
        assertEquals(row("Bean chilli").key, await(vm.dice) { it != null }!!.key)
    }

    @Test
    fun aCollectionIsChangedAndDeletedWithUndoAndItsRecipesStay() {
        vm.newCollection()
        await(vm.collectionEditor) { it != null }
        vm.saveCollection("Summer", "", mapOf(row("Bean chilli").key to true))
        val summer = await(vm.ui) { it.collections.size == 1 }.collections.single()
        vm.showCollection(summer.id)
        vm.editCollection(summer.id)
        val e = await(vm.collectionEditor) { it != null }!!
        assertEquals("Summer", e.name)
        assertEquals(emptyList<String>(), e.taken)
        vm.saveCollection("Winter", "", e.chosen + (row("Mushroom risotto").key to true))
        await(vm.ui) { it.collection?.name == "Winter" && titles(it) == setOf("Bean chilli", "Mushroom risotto") }
        await(vm.collectionEditor) { it == null }
        vm.editCollection(summer.id)
        await(vm.collectionEditor) { it != null }
        vm.deleteCollection()
        // Gone, so every recipe shows again.
        await(vm.ui) { it.collections.isEmpty() && it.library.size == 3 }
        assertNull(vm.ui.value.collection)
        awaitTrue { messages.isNotEmpty() }
        assertEquals("Deleted Winter. Its recipes are still saved", messages.single().text)
        runBlocking { messages.single().undo!!() }
        assertEquals(2, await(vm.ui) { it.collections.size == 1 }.collections.single().recipes.size)
    }
}
