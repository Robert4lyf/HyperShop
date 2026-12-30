package com.robert4lyf.hypershop.ui.recipes

import android.os.Looper
import androidx.compose.runtime.snapshots.Snapshot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.catalog.EntryEdit
import com.robert4lyf.hypershop.catalog.SaveResult
import com.robert4lyf.hypershop.core.merge.UseState
import com.robert4lyf.hypershop.core.model.ParsedBy
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.parse.RuleParser
import com.robert4lyf.hypershop.importing.ImportInput
import com.robert4lyf.hypershop.importing.ImportResult
import com.robert4lyf.hypershop.testutil.CHILLI
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.testutil.await
import com.robert4lyf.hypershop.testutil.readyJob
import com.robert4lyf.hypershop.ui.common.UiMessage
import com.robert4lyf.hypershop.ui.list.add
import com.robert4lyf.hypershop.ui.review.ReviewState
import com.robert4lyf.hypershop.ui.review.ReviewViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RecipesViewModelTest {
    /** The tab on screen: ui is only kept current while something collects it. */
    private fun RecipesViewModel.shown(): RecipesViewModel {
        CoroutineScope(Dispatchers.Main).launch { ui.collect {} }
        return this
    }

    private fun nextReview(vm: RecipesViewModel): Long {
        var id: Long? = null
        val job = CoroutineScope(Dispatchers.Main).launch { id = vm.openReview.first() }
        val end = System.currentTimeMillis() + 5000
        while (id == null && System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        job.cancel()
        return id ?: throw AssertionError("no review opened")
    }

    @Test
    fun editReopensTheRecipeAndSavingReplacesIt() {
        val c = TestContainer.create()
        val first = ReviewViewModel(c, runBlocking { c.readyJob("2 onions", "1 tsp ground cumin", "200g rice") })
        await(first.state) { it is ReviewState.Ready }
        first.setInStock("cat:cumin", true)
        await(first.state) { it is ReviewState.Ready && it.ui.addCount == 2 }
        first.confirm()
        await(first.state) { it is ReviewState.Added }
        val vm = RecipesViewModel(c).shown()
        val use = await(vm.ui) { it.uses.isNotEmpty() }.uses.single()
        vm.edit(use)
        val edit = ReviewViewModel(c, nextReview(vm))
        val keys = { s: ReviewState -> (s as? ReviewState.Ready)?.ui?.aisles?.flatMap { it.second }?.map { it.key }.orEmpty() }
        val ready = (await(edit.state) { it is ReviewState.Ready } as ReviewState.Ready).ui
        assertTrue(ready.editing)
        // As it went on the list: cumin still in stock.
        assertTrue(ready.aisles.flatMap { it.second }.single { it.key == "cat:cumin" }.inStock)
        edit.addLine("3 carrots")
        await(edit.state) { "cat:carrot" in keys(it) }
        edit.removeLine(edit.sheet("cat:onion")!!.lines.single().id)
        await(edit.state) { "cat:onion" !in keys(it) }
        edit.setTitle("Rice and carrots")
        await(edit.state) { it is ReviewState.Ready && it.ui.title == "Rice and carrots" }
        edit.confirm()
        assertEquals("Rice and carrots", (await(edit.state) { it is ReviewState.Added } as ReviewState.Added).edited)
        // The recipe's items were replaced, not added again.
        val list = runBlocking { c.repository.snapshot() }
        assertEquals(setOf("cat:rice", "cat:carrot"), list.liveItems.map { it.mergeKey }.toSet())
        val after = await(vm.ui) { u -> u.uses.singleOrNull()?.title == "Rice and carrots" }.uses.single()
        assertEquals(1, after.inStockCount)
    }

    @Test
    fun recipesStayInTheLibraryAndCanBeAddedAgain() {
        val c = TestContainer.create()
        c.add(*CHILLI)
        val vm = RecipesViewModel(c).shown()
        val use = await(vm.ui) { it.uses.isNotEmpty() && it.library.isNotEmpty() }.uses.single()
        val saved = vm.ui.value.library.single()
        assertEquals("Weeknight chilli", saved.title)
        assertTrue(saved.onList)
        // Off the list, still in the library.
        vm.remove(use)
        val off = await(vm.ui) { it.uses.isEmpty() && it.library.isNotEmpty() }.library.single()
        assertFalse(off.onList)
        // Added again from the library: one entry, now on the list.
        vm.addFromLibrary(off)
        val review = ReviewViewModel(c, nextReview(vm))
        await(review.state) { it is ReviewState.Ready }
        review.confirm()
        await(review.state) { it is ReviewState.Added }
        val again = await(vm.ui) { it.uses.size == 1 && it.library.singleOrNull()?.onList == true }.library.single()
        assertEquals(off.key, again.key)
        assertTrue(again.lastAddedAt >= off.lastAddedAt)
        // Removed from the library; the list keeps its items.
        vm.removeFromLibrary(again)
        await(vm.ui) { it.library.isEmpty() && it.uses.size == 1 }
    }

    @Test
    fun addToListPutsTheSavedRecipeOnTheListPlannedAndUndoTakesBackOnlyWhatIsUnbought() {
        // Step Z: a saved (and corrected) recipe goes on the list at once, as it is, planned and linked; no review screen.
        val c = TestContainer.create()
        c.add(*CHILLI)
        val vm = RecipesViewModel(c).shown()
        val use = await(vm.ui) { it.uses.isNotEmpty() && it.library.isNotEmpty() }.uses.single()
        vm.remove(use)
        val saved = await(vm.ui) { it.uses.isEmpty() && it.library.isNotEmpty() }.library.single()
        val messages = java.util.concurrent.CopyOnWriteArrayList<com.robert4lyf.hypershop.ui.common.UiMessage>()
        CoroutineScope(Dispatchers.Main).launch { vm.events.collect { messages += it } }
        val week = c.planner.currentWeek()
        vm.addToList(saved)
        com.robert4lyf.hypershop.testutil.awaitTrue { messages.any { it.text.startsWith("Added Weeknight chilli · ") } }
        val meal = runBlocking { c.planner.week(week) }.single { it.useId != null }
        assertEquals(saved.key, meal.libraryKey)
        val list = runBlocking { c.repository.snapshot() }
        assertTrue(list.liveItems.isNotEmpty())
        assertTrue(meal.useId in list.uses)
        // One item bought, then Undo: the purchase stays, the rest comes off, and the recipe is off the list.
        val bought = list.liveItems.first().id
        runBlocking { c.repository.tick(bought) }
        runBlocking { messages.first { it.text.startsWith("Added Weeknight chilli") }.undo!!.invoke() }
        val after = runBlocking { c.repository.snapshot() }
        assertEquals(listOf(bought), after.liveItems.map { it.id })
        assertTrue(after.isDone(bought))
        // [hunt-23] The meal is the first add's (the import's, taken off the list above), which this add went on as: as
        // before this add, it is planned and not on the list. Deleted with the Undo, "Most used" forgot the first add.
        assertNull(runBlocking { c.planner.week(week) }.single { it.id == meal.id }.useId)
        await(vm.ui) { it.uses.isEmpty() && !it.library.single().onList }
    }

    @Test
    fun aRecipeBoughtIsNoLongerOnTheShoppingList() {
        // Y.13: everything bought and the shop finished; the card still said "On the shopping list".
        val c = TestContainer.create()
        c.add(*CHILLI)
        val vm = RecipesViewModel(c).shown()
        await(vm.ui) { it.library.singleOrNull()?.onList == true }
        runBlocking {
            for (i in c.repository.snapshot().liveItems) c.repository.tick(i.id)
            c.repository.finishShopping()
        }
        await(vm.ui) { it.library.singleOrNull()?.onList == false }
    }

    /** In the shop with everything ticked, "make it for more" is still the stepper's: Add to list would buy it all again. */
    @Test
    fun aRecipeAllBoughtIsOnTheListUntilTheShopIsFinished() {
        val c = TestContainer.create()
        c.add(*CHILLI)
        val vm = RecipesViewModel(c).shown()
        val use = runBlocking { c.repository.usesOnList() }.single().useId
        runBlocking { for (i in c.repository.snapshot().liveItems) c.repository.tick(i.id) }
        val row = await(vm.ui) { u -> u.uses.singleOrNull()?.progress?.toBuy == 0 && u.library.isNotEmpty() }.library.single()
        assertTrue(row.onList)
        vm.setServings(row, row.servings!! * 2)
        await(vm.ui) { it.uses.single().progress.toBuy > 0 }
        assertEquals(listOf(use), runBlocking { c.repository.usesOnList() }.map { it.useId })
    }

    @Test
    fun theSizeShoppedForOutlivesTheShopForAFortnight() {
        val now = java.util.concurrent.atomic.AtomicLong(1_763_510_400_000)
        val c = TestContainer.create(clock = { now.incrementAndGet() })
        c.add(*CHILLI)
        val first = RecipesViewModel(c).shown()
        val row = await(first.ui) { it.library.singleOrNull()?.servings != null }.library.single()
        first.setServings(row, 12)
        await(first.ui) { it.library.single().cookingFor == 12 }
        runBlocking {
            for (i in c.repository.snapshot().liveItems) c.repository.tick(i.id)
            c.repository.finishShopping()
        }
        // Off the list, and still being cooked: for twelve.
        val shopped = await(first.ui) { !it.library.single().onList }.library.single()
        assertEquals(null, shopped.servings)
        assertEquals(12, shopped.cookingFor)
        // Weeks later it is a recipe for four again.
        now.addAndGet(15L * 24 * 60 * 60 * 1000)
        assertEquals(null, await(RecipesViewModel(c).shown().ui) { it.library.isNotEmpty() }.library.single().cookingFor)
    }

    @Test
    fun onTheListTheCardsServingsRescaleItAndRemoveFromListKeepsWhatWasBought() {
        // Step AA: the card's "− Serves N +" and its menu's "Remove from list", through Planner and removeFromList.
        val c = TestContainer.create()
        c.add(*CHILLI)
        val vm = RecipesViewModel(c).shown()
        val got = java.util.concurrent.CopyOnWriteArrayList<UiMessage>()
        val watching = CoroutineScope(Dispatchers.Main).launch { vm.events.collect { got += it } }
        val row = await(vm.ui) { it.library.singleOrNull()?.onList == true && it.library.single().servings != null }.library.single()
        assertEquals(1, row.listCount)
        val use = runBlocking { c.repository.usesOnList() }.single()
        vm.setServings(row, row.servings!! * 2)
        await(vm.ui) { it.library.single().servings == row.servings * 2 }
        assertEquals(row.servings * 2, runBlocking { c.repository.snapshot() }.uses[use.useId]!!.servings)
        // The cooking view opens at the size shopped for.
        assertEquals(row.servings * 2, vm.ui.value.library.single().cookingFor)
        // One item bought, then Remove from list: the purchase stays, the rest goes; Undo puts the rest back.
        val bought = runBlocking { c.repository.snapshot() }.liveItems.first().id
        runBlocking { c.repository.tick(bought) }
        vm.removeFromList(await(vm.ui) { it.library.single().onList }.library.single())
        com.robert4lyf.hypershop.testutil.awaitTrue { got.any { it.text == "Removed Weeknight chilli from the list" } }
        val after = runBlocking { c.repository.snapshot() }
        assertEquals(listOf(bought), after.liveItems.map { it.id })
        assertTrue(after.isDone(bought))
        await(vm.ui) { !it.library.single().onList }
        runBlocking { got.first { it.text == "Removed Weeknight chilli from the list" }.undo!!.invoke() }
        await(vm.ui) { it.library.single().onList }
        watching.cancel()
    }

    private fun com.robert4lyf.hypershop.di.AppContainer.saved(
        title: String,
        vararg lines: String,
    ): String =
        runBlocking {
            val parser = RuleParser(catalog)
            val stored =
                repository.storeRecipe(
                    "https://example.com/${title.lowercase().replace(' ', '-')}", title, 4, UnitLocale.METRIC, "WEB",
                    com.robert4lyf.hypershop.core.model.ParsedBy.RULES, null, false, lines.map { parser.parse(it) },
                )
            repository.saveToLibrary(stored.recipe.id, null)
            repository.libraryKeyOf(stored.recipe.id)!!
        }

    @Test
    fun anAddAfterAnUndoneOneSpeaksForItselfOnly() {
        val c = TestContainer.create()
        val keys = listOf(c.saved("Soup", "2 onions"), c.saved("Stew", "3 carrots"))
        val vm = RecipesViewModel(c).shown()
        val got = java.util.concurrent.CopyOnWriteArrayList<UiMessage>()
        val watching = CoroutineScope(Dispatchers.Main).launch { vm.events.collect { got += it } }
        val rows = await(vm.ui) { it.library.size == 2 }.library.associateBy { it.key }
        vm.addToList(rows.getValue(keys[0]))
        com.robert4lyf.hypershop.testutil.awaitTrue { got.size == 1 }
        runBlocking { got[0].undo!!.invoke() }
        vm.addToList(rows.getValue(keys[1]))
        com.robert4lyf.hypershop.testutil.awaitTrue { got.size == 2 }
        assertEquals("Added Stew · 1 to buy", got[1].text)
        watching.cancel()
    }

    /** Marked by hand, on its own in the group; the dice leaves it be; Cooked clears it; each with Undo. */
    @Test
    fun aRecipeIsMarkedReadyToCookAndCooked() {
        val c = TestContainer.create()
        val stew = c.saved("Stew", "2 onions")
        c.saved("Dal", "200g red lentils")
        val vm = RecipesViewModel(c).shown()
        val got = java.util.concurrent.CopyOnWriteArrayList<UiMessage>()
        val watching = CoroutineScope(Dispatchers.Main).launch { vm.events.collect { got += it } }
        await(vm.ui) { it.library.size == 2 }
        vm.markReady(vm.ui.value.library.single { it.key == stew })
        val ready = await(vm.ui) { it.ready.isNotEmpty() }.ready.single()
        assertEquals(stew, ready.key)
        com.robert4lyf.hypershop.testutil.awaitTrue { got.size == 1 }
        assertEquals("Stew is ready to cook", got[0].text)
        vm.rollDice()
        assertTrue(vm.dice.value!!.key != stew)
        vm.passDice()
        assertEquals(null, vm.dice.value!!.key)
        vm.closeDice()
        vm.markCooked(ready)
        await(vm.ui) { it.ready.isEmpty() }
        com.robert4lyf.hypershop.testutil.awaitTrue { got.size == 2 }
        assertEquals("Cooked Stew", got[1].text)
        runBlocking { got[1].undo!!() }
        assertEquals(ready.readySince, await(vm.ui) { it.ready.isNotEmpty() }.ready.single().readySince)
        // In the cooking view, which says it and undoes it itself.
        vm.markCooked(ready, say = false)
        await(vm.ui) { it.ready.isEmpty() }
        vm.undoCooked(ready)
        await(vm.ui) { it.ready.isNotEmpty() }
        assertEquals(2, got.size)
        watching.cancel()
    }

    @Test
    fun addsWhileTheMessageIsUpMakeOneMessageWhoseUndoTakesThemAllBack() {
        // Step AA.7: three quick adds, one "3 recipes added" message; its Undo takes back all three (only the unbought).
        val c = TestContainer.create()
        val keys =
            listOf(
                c.saved("Chilli", "2 onions", "500g beef mince"),
                c.saved("Dal", "200g red lentils"),
                c.saved("Pesto pasta", "300g penne"),
            )
        val vm = RecipesViewModel(c).shown()
        val got = java.util.concurrent.CopyOnWriteArrayList<UiMessage>()
        val watching = CoroutineScope(Dispatchers.Main).launch { vm.events.collect { got += it } }
        val rows = await(vm.ui) { it.library.size == 3 }.library.associateBy { it.key }
        for ((i, k) in keys.withIndex()) {
            vm.addToList(rows.getValue(k))
            com.robert4lyf.hypershop.testutil.awaitTrue { got.size == i + 1 }
        }
        assertEquals("Added Chilli · 2 to buy", got[0].text)
        assertEquals("2 recipes added · 3 to buy", got[1].text)
        assertEquals("3 recipes added · 4 to buy", got[2].text)
        assertEquals(3, runBlocking { c.repository.usesOnList() }.size)
        // The mince is bought before Undo: it stays, bought; everything else comes off, and the week's meals go.
        val mince = runBlocking { c.repository.snapshot() }.itemByKey("cat:beef_mince")!!.id
        runBlocking { c.repository.tick(mince) }
        runBlocking { got[2].undo!!.invoke() }
        val after = runBlocking { c.repository.snapshot() }
        assertEquals(listOf(mince), after.liveItems.map { it.id })
        assertTrue(after.isDone(mince))
        assertTrue(runBlocking { c.planner.week(c.planner.currentWeek()) }.none { it.libraryKey in keys.drop(1) })
        // Once the message's seconds are over, the next add has a message of its own.
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(6))
        vm.addToList(rows.getValue(keys[1]))
        com.robert4lyf.hypershop.testutil.awaitTrue { got.size == 4 }
        assertTrue(got[3].text, got[3].text.startsWith("Added Dal"))
        watching.cancel()
    }

    @Test
    fun aDoubleTapOnAddToListAddsTheRecipeOnce() {
        // Review 2026-11-23, G: nothing held a second tap, so two uses went on and every ingredient doubled.
        val c = TestContainer.create()
        val key = c.saved("Dal", "200g red lentils")
        val vm = RecipesViewModel(c).shown()
        val got = java.util.concurrent.CopyOnWriteArrayList<UiMessage>()
        val watching = CoroutineScope(Dispatchers.Main).launch { vm.events.collect { got += it } }
        val row = await(vm.ui) { it.library.size == 1 }.library.single { it.key == key }
        vm.addToList(row)
        vm.addToList(row)
        com.robert4lyf.hypershop.testutil.awaitTrue { got.size == 1 }
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        assertEquals("Added Dal · 1 to buy", got.single().text)
        assertEquals(1, runBlocking { c.repository.usesOnList() }.size)
        watching.cancel()
    }

    @Test
    fun theDiceOffersEachRecipeNotOnTheListOnceAndYesAddsIt() {
        // "Pick for me": never one on the list; a "No" is not offered again, even with the dice put away, until Start
        // again; "Yes" is the card's own Add to list.
        val c = TestContainer.create()
        val keys =
            listOf(
                c.saved("Chilli", "2 onions"),
                c.saved("Dal", "200g red lentils"),
                c.saved("Pesto pasta", "300g penne"),
            )
        val vm = RecipesViewModel(c, kotlin.random.Random(3)).shown()
        val rows = await(vm.ui) { it.library.size == 3 }.library.associateBy { it.key }
        vm.addToList(rows.getValue(keys[0]))
        await(vm.ui) { it.library.single { r -> r.key == keys[0] }.onList }
        vm.rollDice()
        val first = vm.dice.value!!.key!!
        vm.passDice()
        val second = vm.dice.value!!.key!!
        assertEquals(keys.drop(1).toSet(), setOf(first, second))
        vm.passDice()
        assertEquals(null, vm.dice.value!!.key)
        assertEquals(setOf(first, second), vm.dice.value!!.passed)
        vm.closeDice()
        assertEquals(null, vm.dice.value)
        vm.rollDice()
        assertEquals(null, vm.dice.value!!.key)
        vm.restartDice()
        val again = vm.dice.value!!.key!!
        assertTrue(again in keys.drop(1))
        vm.acceptDice(rows.getValue(again))
        assertEquals(null, vm.dice.value)
        await(vm.ui) { it.library.single { r -> r.key == again }.onList }
        assertEquals(2, runBlocking { c.repository.usesOnList() }.size)
        val week = c.planner.currentWeek()
        assertTrue(runBlocking { c.planner.week(week) }.any { it.libraryKey == again && it.useId != null })
    }

    @Test
    fun theDiceRollsOnlyAmongTheRecipesShown() {
        val c = TestContainer.create()
        val dal = c.saved("Dal", "200g red lentils")
        c.saved("Pesto pasta", "300g penne")
        runBlocking { c.repository.setRating(dal, 5) }
        val vm = RecipesViewModel(c, kotlin.random.Random(1)).shown()
        vm.showHighlyRated(true)
        await(vm.ui) { it.library.map { r -> r.key } == listOf(dal) }
        repeat(5) {
            vm.restartDice()
            assertEquals(dal, vm.dice.value!!.key)
        }
    }

    @Test
    fun removingFromTheListOrTheLibraryCanBeUndone() {
        val c = TestContainer.create()
        c.add(*CHILLI)
        val vm = RecipesViewModel(c).shown()
        val got = mutableListOf<UiMessage>()
        val watching = CoroutineScope(Dispatchers.Main).launch { vm.events.collect { got += it } }
        val use = await(vm.ui) { it.uses.isNotEmpty() && it.library.isNotEmpty() }.uses.single()
        vm.remove(use)
        await(vm.ui) { it.uses.isEmpty() && got.size == 1 }
        assertEquals("Removed Weeknight chilli from the list", got[0].text)
        runBlocking { got[0].undo!!.invoke() }
        // Back as it was: the use, its items and the library's "on your list".
        val back = await(vm.ui) { it.uses.size == 1 && it.library.single().onList }
        assertEquals(use.progress, back.uses.single().progress)
        assertTrue(runBlocking { c.repository.snapshot() }.itemByKey("cat:onion") != null)
        vm.removeFromLibrary(back.library.single())
        await(vm.ui) { it.library.isEmpty() && got.size == 2 }
        assertEquals("Deleted Weeknight chilli", got[1].text)
        runBlocking { got[1].undo!!.invoke() }
        assertEquals("Weeknight chilli", await(vm.ui) { it.library.size == 1 }.library.single().title)
        watching.cancel()
    }

    /** [hunt-23] "Delete recipe" tapped twice is one delete, with the Undo that works; and an edit of what is still on the list doesn't bring the recipe back. */
    @Test
    fun aDeletedRecipeStaysDeleted() {
        val c = TestContainer.create()
        c.add(*CHILLI)
        val vm = RecipesViewModel(c).shown()
        val got = mutableListOf<UiMessage>()
        val watching = CoroutineScope(Dispatchers.Main).launch { vm.events.collect { got += it } }
        val row = await(vm.ui) { it.uses.isNotEmpty() && it.library.isNotEmpty() }.library.single()
        vm.removeFromLibrary(row)
        vm.removeFromLibrary(row)
        await(vm.ui) { it.library.isEmpty() && got.isNotEmpty() }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("Deleted Weeknight chilli"), got.map { it.text })
        runBlocking { got[0].undo!!.invoke() }
        await(vm.ui) { it.library.size == 1 }
        vm.removeFromLibrary(vm.ui.value.library.single())
        val use = await(vm.ui) { it.library.isEmpty() && it.uses.isNotEmpty() }.uses.single()
        // Its shopping is still on the list: edited there, it is of this shopping only.
        vm.edit(use)
        val edit = ReviewViewModel(c, nextReview(vm))
        await(edit.state) { it is ReviewState.Ready }
        edit.addLine("3 carrots")
        await(edit.state) { s -> (s as? ReviewState.Ready)?.ui?.aisles?.flatMap { it.second }?.any { it.key == "cat:carrot" } == true }
        edit.confirm()
        await(edit.state) { it is ReviewState.Added }
        assertTrue(runBlocking { c.repository.snapshot() }.itemByKey("cat:carrot") != null)
        assertTrue(runBlocking { c.repository.observeLibrary().first() }.isEmpty())
        watching.cancel()
    }

    @Test
    fun undoOfRemoveSaysSoWhenTheRecipeIsGone() {
        val c = TestContainer.create()
        c.add(*CHILLI)
        val vm = RecipesViewModel(c).shown()
        val got = mutableListOf<UiMessage>()
        val watching = CoroutineScope(Dispatchers.Main).launch { vm.events.collect { got += it } }
        val use = await(vm.ui) { it.uses.isNotEmpty() }.uses.single()
        vm.remove(use)
        await(vm.ui) { it.uses.isEmpty() && got.size == 1 }
        // The copy went meanwhile, as the start-up purge does once it is forgotten and old.
        runBlocking { c.db.dao().deleteRecipe(use.recipeId!!) }
        runBlocking { got[0].undo!!.invoke() }
        assertEquals("Can't undo: the shopping list has changed since", await(vm.ui) { got.size == 2 }.let { got[1].text })
        assertTrue(vm.ui.value.uses.isEmpty())
        assertTrue(runBlocking { c.repository.snapshot() }.liveItems.isEmpty())
        watching.cancel()
    }

    @Test
    fun aSynonymSavedInTheLibraryIsFoundBySearch() {
        val c = TestContainer.create()
        c.add(*CHILLI)
        val vm = RecipesViewModel(c).shown()
        await(vm.ui) { it.library.isNotEmpty() }
        vm.onSearchText("zorble")
        Snapshot.sendApplyNotifications()
        assertTrue(await(vm.ui) { it.terms == listOf("zorble") }.library.isEmpty())
        val onion = EntryEdit.of(c.catalog.byId.getValue("onion"))
        assertTrue(runBlocking { c.library.save(onion.copy(synonyms = onion.synonyms + "zorble")) } is SaveResult.Saved)
        // Searched again: the index was built before the edit and must not be reused.
        vm.clearSearch()
        Snapshot.sendApplyNotifications()
        await(vm.ui) { it.terms.isEmpty() }
        vm.onSearchText("zorble")
        Snapshot.sendApplyNotifications()
        val hits = await(vm.ui) { it.terms == listOf("zorble") && it.library.isNotEmpty() }
        assertEquals(listOf("Weeknight chilli"), hits.library.map { it.title })
    }

    @Test
    fun aCookbookRecipeKeepsItsBookAndPage() {
        val c = TestContainer.create()
        // As "+ › Photo of a recipe" leaves it once Claude has read the photo.
        val raw = listOf("4 eggs", "400g tin chopped tomatoes")
        val result =
            ImportResult(
                url = null,
                title = "Shakshuka",
                servings = 2,
                locale = UnitLocale.METRIC,
                method = "PHOTO",
                lines = RuleParser().parseLines(raw),
                rawLines = raw,
                book = "Simple",
            )
        val review = ReviewViewModel(c, runBlocking { c.importJobs.enqueueReady(ImportInput("", "Photo of a recipe"), result) })
        val ui = (await(review.state) { it is ReviewState.Ready } as ReviewState.Ready).ui
        assertTrue(ui.cookbook)
        assertEquals("Simple", ui.book)
        // The page, added on the review screen.
        review.setBook("Ottolenghi Simple", " 142 ")
        await(review.state) { it is ReviewState.Ready && it.ui.page == "142" && it.ui.book == "Ottolenghi Simple" }
        review.confirm()
        await(review.state) { it is ReviewState.Added }

        val vm = RecipesViewModel(c).shown()
        val loaded = await(vm.ui) { it.library.isNotEmpty() && it.uses.isNotEmpty() }
        assertEquals("Ottolenghi Simple · p. 142", loaded.library.single().bookRef)
        assertEquals("Ottolenghi Simple · p. 142", loaded.uses.single().bookRef)
        // The photo form starts with the book used last.
        assertEquals("Ottolenghi Simple", loaded.lastBook)
        // Searching by the book finds it.
        vm.onSearchText("ottolenghi")
        Snapshot.sendApplyNotifications()
        await(vm.ui) { it.terms.isNotEmpty() && it.library.singleOrNull()?.title == "Shakshuka" }

        // Edit keeps the book and page.
        vm.edit(loaded.uses.single())
        val edit = ReviewViewModel(c, nextReview(vm))
        val reopened = (await(edit.state) { it is ReviewState.Ready } as ReviewState.Ready).ui
        assertEquals("Ottolenghi Simple" to "142", reopened.book to reopened.page)
    }

    @Test
    fun addedByHandCanBeEditedLikeARecipe() {
        val c = TestContainer.create()
        runBlocking {
            for (line in listOf("2 onions", "500g beef mince")) {
                val p = c.ruleParser.parse(line)
                c.repository.manualAdd(p.name, p.shopBase(UnitLocale.METRIC), p.shopUnit)
            }
        }
        val vm = RecipesViewModel(c).shown()
        val byHand = await(vm.ui) { it.uses.isNotEmpty() }.uses.single()
        assertEquals(null, byHand.recipeId)
        vm.edit(byHand)
        val edit = ReviewViewModel(c, nextReview(vm))
        val keys = { s: ReviewState -> (s as? ReviewState.Ready)?.ui?.aisles?.flatMap { it.second }?.map { it.key }.orEmpty() }
        val ready = (await(edit.state) { it is ReviewState.Ready } as ReviewState.Ready).ui
        assertTrue(ready.editing && ready.byHand && !ready.cookbook)
        assertEquals(setOf("cat:onion", "cat:beef_mince"), keys(edit.state.value).toSet())
        edit.removeLine(edit.sheet("cat:onion")!!.lines.single().id)
        await(edit.state) { "cat:onion" !in keys(it) }
        edit.addLine("1 leek")
        await(edit.state) { "cat:leek" in keys(it) }
        edit.confirm()
        await(edit.state) { it is ReviewState.Added }
        // Still hand-added: one use with no recipe, and nothing in the library.
        val after = await(vm.ui) { u -> u.uses.singleOrNull()?.progress?.toBuy == 2 }
        assertEquals(null, after.uses.single().recipeId)
        assertEquals("Miscellaneous", after.uses.single().title)
        assertTrue(after.library.isEmpty())
        val list = runBlocking { c.repository.snapshot() }
        assertEquals(setOf("cat:beef_mince", "cat:leek"), list.liveItems.map { it.mergeKey }.toSet())
        // A new typed item joins the same card.
        runBlocking {
            val p = c.ruleParser.parse("milk")
            c.repository.manualAdd(p.name, p.shopBase(UnitLocale.METRIC), p.shopUnit)
        }
        assertEquals(3, await(vm.ui) { u -> u.uses.singleOrNull()?.progress?.toBuy == 3 }.uses.single().progress.toBuy)
    }

    @Test
    fun aRecipeStaysOnceEverythingIsBoughtAndHandAddedGoes() {
        val c = TestContainer.create()
        c.add(*CHILLI)
        runBlocking {
            val p = c.ruleParser.parse("bin bags")
            c.repository.manualAdd(p.name, p.shopBase(UnitLocale.METRIC), p.shopUnit)
        }
        val vm = RecipesViewModel(c).shown()
        await(vm.ui) { it.uses.size == 2 }
        // Everything bought: tick it all, then Finish shopping.
        runBlocking {
            for (item in c.repository.snapshot().liveItems) c.repository.toggle(item.id)
            c.repository.finishShopping()
        }
        val after = await(vm.ui) { u -> u.uses.size == 1 && u.uses.single().progress.state == UseState.ALL_BOUGHT }
        // The recipe is still there to cook; the hand-added card went with its items.
        assertEquals("Weeknight chilli", after.uses.single().title)
        // And "Remove from list" still clears it.
        vm.remove(after.uses.single())
        await(vm.ui) { it.uses.isEmpty() }
    }

    @Test
    fun editingASavedRecipeChangesTheLibraryAndNotTheList() {
        val c = TestContainer.create()
        c.add(*CHILLI)
        val vm = RecipesViewModel(c).shown()
        val start = await(vm.ui) { it.uses.isNotEmpty() && it.library.isNotEmpty() }
        val items = runBlocking { c.repository.snapshot() }.liveItems.size
        vm.editSaved(start.library.single())
        val edit = ReviewViewModel(c, nextReview(vm))
        // On the list already, but an edit adds nothing: no "add again?".
        val ready = await(edit.state) { it is ReviewState.Ready } as ReviewState.Ready
        assertTrue(ready.ui.editing)
        // Nothing goes on the list from here, so no in-stock: just the ingredients and what it serves.
        assertTrue(ready.ui.savedOnly)
        assertTrue(ready.ui.summary, ready.ui.summary.endsWith(" ingredients"))
        edit.addLine("1 lime")
        await(edit.state) { s -> s is ReviewState.Ready && s.ui.changed }
        edit.confirm()
        assertEquals("Weeknight chilli", (await(edit.state) { it is ReviewState.Added } as ReviewState.Added).edited)
        val after = await(vm.ui) { u -> u.library.singleOrNull()?.lines == start.library.single().lines + 1 }
        assertEquals(start.library.single().key, after.library.single().key)
        // The list is as it was, and nothing waits to be reviewed.
        assertEquals(items, runBlocking { c.repository.snapshot() }.liveItems.size)
        assertTrue(runBlocking { c.importJobs.ready.first() }.isEmpty())
    }

    @Test
    fun aRecipePutOnTheListNamesWhatGoesWellWithItUntilItIsClosedOrTheTabLeft() {
        val c = TestContainer.create()
        val curry = c.saved("Curry", "200ml coconut milk", "Fresh coriander, to serve", "2 onions")
        val soup = c.saved("Soup", "200ml coconut milk", "2 onions")
        val tacos = c.saved("Tacos", "Fresh coriander, to serve", "300g beef mince")
        c.saved("Pasta", "300g penne", "2 onions")
        val vm = RecipesViewModel(c).shown()
        CoroutineScope(Dispatchers.Main).launch { vm.goesWell.collect {} }
        val before = await(vm.ui) { it.library.size == 4 }.library
        assertEquals(null, vm.goesWell.value.added)
        vm.addToList(before.first { it.key == curry })
        val added = await(vm.goesWell) { it.added != null }.added!!
        assertEquals(curry to "Curry", added.key to added.title)
        assertEquals(
            listOf(soup to "1 tin of coconut milk does both", tacos to "Shares coriander"),
            added.rows.map { it.row.key to it.why },
        )
        // Most used, and the card stays where it was tapped until the tab is left.
        assertEquals(before.map { it.key }, await(vm.ui) { u -> u.library.any { it.onList } }.library.map { it.key })
        // One of them added: it says so in its place, and the other stays in its own (bug hunt, December: the second
        // tap of a double tap added whatever moved up under the finger).
        vm.addSuggested(before.first { it.key == soup })
        val then = await(vm.goesWell) { g -> g.added?.rows?.any { it.row.onList } == true }.added!!
        assertEquals(listOf(soup to true, tacos to false), then.rows.map { it.row.key to it.row.onList })
        vm.settle()
        await(vm.goesWell) { it.added == null }
        await(vm.ui) { u -> u.library.take(2).map { it.key }.toSet() == setOf(curry, soup) }
    }

    @Test
    fun whatGoesWellWithARecipeIsOnItsPageThoseOnTheListFirst() {
        val c = TestContainer.create()
        val curry = c.saved("Curry", "200ml coconut milk", "Fresh coriander, to serve")
        val soup = c.saved("Soup", "200ml coconut milk")
        val tacos = c.saved("Tacos", "Fresh coriander, to serve")
        val vm = RecipesViewModel(c).shown()
        CoroutineScope(Dispatchers.Main).launch { vm.goesWell.collect {} }
        val rows = await(vm.ui) { it.library.size == 3 }.library.associateBy { it.key }
        vm.openDetail(rows.getValue(curry))
        val page = await(vm.goesWell) { it.page != null }.page!!
        assertEquals(listOf(soup, tacos), page.rows.map { it.row.key })
        // On the list for twice as many, the soup takes the tin whole; and what is on the list comes first.
        vm.addToList(rows.getValue(tacos))
        vm.addToList(rows.getValue(soup))
        await(vm.ui) { u -> u.library.count { it.onList } == 2 }
        vm.setServings(rows.getValue(soup), 8)
        val then = await(vm.goesWell) { it.page?.rows?.size == 1 }.page!!
        assertEquals(tacos to true, then.rows.single().row.let { it.key to it.onList })
        // And so it is when it is on the list twice for as many as it is written for (bug hunt, December).
        vm.setServings(rows.getValue(soup), 4)
        await(vm.goesWell) { it.page?.rows?.size == 2 }
        runBlocking { c.putRecipeOnList(soup) }
        await(vm.goesWell) { it.page?.rows?.size == 1 }
        vm.closeDetail()
        await(vm.goesWell) { it.page == null }
    }

    @Test
    fun aRecipeTakenBackOffTheListTakesItsSuggestionsWithIt() {
        val c = TestContainer.create()
        val curry = c.saved("Curry", "200ml coconut milk")
        val soup = c.saved("Soup", "200ml coconut milk")
        val vm = RecipesViewModel(c).shown()
        CoroutineScope(Dispatchers.Main).launch { vm.goesWell.collect {} }
        val rows = await(vm.ui) { it.library.size == 2 }.library.associateBy { it.key }
        val got = java.util.concurrent.CopyOnWriteArrayList<UiMessage>()
        CoroutineScope(Dispatchers.Main).launch { vm.events.collect { got += it } }
        vm.addToList(rows.getValue(curry))
        await(vm.goesWell) { it.added != null }
        com.robert4lyf.hypershop.testutil.awaitTrue { got.isNotEmpty() }
        runBlocking { got.last().undo!!.invoke() }
        await(vm.goesWell) { it.added == null }
        // And closed by hand.
        vm.addToList(rows.getValue(soup))
        assertEquals(curry, await(vm.goesWell) { it.added?.key == soup }.added!!.rows.single().row.key)
        vm.closeGoesWell()
        await(vm.goesWell) { it.added == null }
    }

    @Test
    fun aRecipeThatDoesNotSayWhatItServesIsGivenANumberFromItsCardOrItsEdit() {
        val c = TestContainer.create()
        val first = ReviewViewModel(c, runBlocking { c.readyJob("2 onions", "300g farfalle", servings = null) })
        await(first.state) { it is ReviewState.Ready }
        first.confirm()
        await(first.state) { it is ReviewState.Added }
        val vm = RecipesViewModel(c).shown()
        val row = await(vm.ui) { it.library.singleOrNull()?.onList == true }.library.single()
        assertEquals(null, row.servings)
        val list = runBlocking { c.repository.snapshot() }.contributions
        // From its card: the stepper takes the place of "Set servings", and nothing on the list moves.
        vm.setRecipeServings(row, 4)
        val given = await(vm.ui) { it.library.single().servings == 4 }.library.single()
        assertEquals(4, given.writtenFor)
        assertEquals(list, runBlocking { c.repository.snapshot() }.contributions)
        // From Edit, corrected: the amounts shown there stay as the recipe has them.
        vm.editSaved(given)
        val edit = ReviewViewModel(c, nextReview(vm))
        val ready = await(edit.state) { it is ReviewState.Ready } as ReviewState.Ready
        assertEquals(4, ready.ui.servings)
        edit.setServings(6)
        val changed = await(edit.state) { it is ReviewState.Ready && it.ui.servings == 6 } as ReviewState.Ready
        assertEquals(ready.ui.aisles, changed.ui.aisles)
        edit.confirm()
        await(edit.state) { it is ReviewState.Added }
        val after = await(vm.ui) { it.library.single().servings == 6 }.library.single()
        assertEquals(6, after.writtenFor)
        assertEquals(list, runBlocking { c.repository.snapshot() }.contributions)
    }

    @Test
    fun leavingAnEditOrALibraryReAddLeavesNothingReadyToReview() {
        val c = TestContainer.create()
        c.add(*CHILLI)
        val vm = RecipesViewModel(c).shown()
        val start = await(vm.ui) { it.uses.isNotEmpty() && it.library.isNotEmpty() }
        // Edit, then Back (which is Cancel on these).
        vm.edit(start.uses.single())
        val edit = ReviewViewModel(c, nextReview(vm))
        await(edit.state) { it is ReviewState.Ready }
        assertTrue(edit.isThrowaway)
        edit.cancel()
        await(edit.state) { it is ReviewState.Cancelled }
        runBlocking { edit.discardForGood() }
        // "Add" from the library, then Back.
        vm.addFromLibrary(start.library.single())
        val again = ReviewViewModel(c, nextReview(vm))
        // Already on the list: the review asks first, as it does in the app.
        await(again.state) { it is ReviewState.AlreadyOnList }
        again.addAgain()
        await(again.state) { it is ReviewState.Ready }
        assertTrue(again.isThrowaway)
        again.cancel()
        await(again.state) { it is ReviewState.Cancelled }
        runBlocking { again.discardForGood() }
        assertTrue(runBlocking { c.importJobs.ready.first() }.isEmpty())
        // The recipe on the list is untouched.
        assertEquals(1, await(vm.ui) { it.uses.size == 1 }.uses.size)
    }

    @Test
    fun renamingShowsOnTheListAndInTheLibrary() {
        val c = TestContainer.create()
        c.add(*CHILLI)
        runBlocking {
            val p = c.ruleParser.parse("bin bags")
            c.repository.manualAdd(p.name, p.shopBase(UnitLocale.METRIC), p.shopUnit)
        }
        val vm = RecipesViewModel(c).shown()
        val start = await(vm.ui) { it.uses.size == 2 && it.library.size == 1 }
        val chilli = start.uses.first { it.recipeId != null }
        val byHand = start.uses.first { it.recipeId == null }
        assertEquals("Miscellaneous", byHand.title)
        // From the list: the library shows it too.
        vm.rename(chilli, "  Friday chilli ")
        val renamed =
            await(vm.ui) { u -> u.library.single().title == "Friday chilli" && u.uses.any { it.title == "Friday chilli" } }
        assertEquals(chilli.useId, renamed.uses.first { it.title == "Friday chilli" }.useId)
        // From the library: the list shows it too.
        vm.renameSaved(renamed.library.single(), "Chilli")
        await(vm.ui) { u -> u.uses.any { it.title == "Chilli" } && u.library.single().title == "Chilli" }
        // "Miscellaneous" becomes "Household", and stays so after Finish shopping.
        vm.rename(byHand, "Household")
        await(vm.ui) { u -> u.uses.any { it.recipeId == null && it.title == "Household" } }
        runBlocking {
            c.repository.finishShopping()
            val p = c.ruleParser.parse("washing up liquid")
            c.repository.manualAdd(p.name, p.shopBase(UnitLocale.METRIC), p.shopUnit)
        }
        assertEquals("Household", runBlocking { c.repository.manualTitle() })
        // Blank puts the old name back.
        vm.rename(byHand, " ")
        await(vm.ui) { u -> u.uses.any { it.recipeId == null && it.title == "Miscellaneous" } }
    }

    @Test
    fun aRecipeOnTheListOpensWithItsIngredientsInStockMarked() {
        val c = TestContainer.create()
        c.add(*CHILLI)
        runBlocking {
            val p = c.ruleParser.parse("bin bags")
            c.repository.manualAdd(p.name, p.shopBase(UnitLocale.METRIC), p.shopUnit)
        }
        val vm = RecipesViewModel(c).shown()
        val uses = await(vm.ui) { it.uses.size == 2 }.uses
        vm.openUse(uses.first { it.recipeId != null })
        val d = await(vm.useDetail) { it != null }!!
        val lines = d.sections.flatMap { it.second }
        assertEquals(CHILLI.toList(), lines.map { it.text })
        // Salt and olive oil (staples) were left out as in stock; the soured-cream garnish went on (X.3).
        assertEquals(2, lines.count { it.inStock })
        vm.closeUse()
        // Hand-added: the items as they are.
        vm.openUse(uses.first { it.recipeId == null })
        val hand = await(vm.useDetail) { it?.use?.recipeId == null && it != null }!!
        assertEquals(listOf("bin bags"), hand.sections.single().second.map { it.text.lowercase() })
    }

    @Test
    fun aLineReadAsSeveralIngredientsShowsOnceOnBothItsPages() {
        val c = TestContainer.create()
        val pinch = "1 pinch Salt and pepper"
        val salad = "salt, feta and coriander, to finish"

        fun part(
            raw: String,
            name: String,
            from: Int,
        ) = c.ruleParser.parse(name).copy(raw = raw, sourceLine = from)
        val lines =
            listOf(c.ruleParser.parse("2 onions").copy(sourceLine = 0), part(pinch, "salt", 1), part(pinch, "black pepper", 1)) +
                listOf("salt", "feta", "coriander").map { part(salad, it, 2) }
        runBlocking {
            val url = "https://example.com/casserole"
            val s = c.repository.storeRecipe(url, "Casserole", 4, UnitLocale.METRIC, "WEB", ParsedBy.RULES, null, false, lines)
            c.repository.saveToLibrary(s.recipe.id, null)
        }
        val vm = RecipesViewModel(c).shown()
        val row = await(vm.ui) { it.library.isNotEmpty() }.library.single()
        vm.openDetail(row)
        assertEquals(listOf("2 onions", pinch, salad), await(vm.detail) { it != null }!!.sections.flatMap { it.second })
        vm.closeDetail()
        // On the list: salt and pepper are staples, so one line is all at home and one only in part.
        vm.addToList(row)
        vm.openUse(await(vm.ui) { it.uses.isNotEmpty() }.uses.single())
        assertEquals(
            listOf(UseLine("2 onions"), UseLine(pinch, inStock = true), UseLine(salad, partInStock = listOf("salt"))),
            await(vm.useDetail) { it != null }!!.sections.flatMap { it.second },
        )
    }

    @Test
    fun aSavedRecipeOpensWithItsIngredients() {
        val c = TestContainer.create()
        c.add(*CHILLI)
        val vm = RecipesViewModel(c).shown()
        val row = await(vm.ui) { it.library.isNotEmpty() }.library.single()
        vm.openDetail(row)
        val d = await(vm.detail) { it != null }!!
        assertEquals(CHILLI.toList(), d.sections.flatMap { it.second })
        assertEquals(4, d.servings)
        vm.closeDetail()
        assertEquals(null, vm.detail.value)
    }

    @Test
    fun searchByWhatYouHaveOrWhatYouFancy() {
        val c = TestContainer.create()
        c.add(*CHILLI)
        val vm0 = RecipesViewModel(c)
        runBlocking { c.readyJob("250g chestnut mushrooms", "1 onion", "300g risotto rice", title = "Mushroom risotto") }.let { job ->
            val r = ReviewViewModel(c, job)
            await(r.state) { it is ReviewState.Ready }
            r.confirm()
            await(r.state) { it is ReviewState.Added }
        }
        val vm = vm0.shown()
        await(vm.ui) { it.library.size == 2 }
        // Half a word already finds it, while typing.
        vm.onSearchText("mush")
        Snapshot.sendApplyNotifications()
        assertEquals(listOf("Mushroom risotto"), await(vm.ui) { it.terms == listOf("mush") }.library.map { it.title })
        vm.onSearchText("mushroom")
        Snapshot.sendApplyNotifications()
        val hits = await(vm.ui) { it.terms == listOf("mushroom") }
        assertEquals(listOf("Mushroom risotto"), hits.library.map { it.title })
        assertEquals("chestnut mushroom", hits.library.single().uses)
        // What you have in: Enter makes a chip; the recipe using both comes first.
        vm.commitSearch()
        vm.onSearchText("onion")
        Snapshot.sendApplyNotifications()
        val both = await(vm.ui) { it.terms == listOf("mushroom", "onion") }
        assertEquals(listOf("Mushroom risotto", "Weeknight chilli"), both.library.map { it.title })
        vm.clearSearch()
        Snapshot.sendApplyNotifications()
        assertEquals(2, await(vm.ui) { it.terms.isEmpty() }.library.size)
    }

    @Test
    fun usesCountInStockAndRemove() {
        val c = TestContainer.create()
        c.add(*CHILLI)
        val vm = RecipesViewModel(c).shown()
        val use = await(vm.ui) { it.uses.isNotEmpty() }.uses.single()
        assertEquals("Weeknight chilli", use.title)
        assertEquals(4, use.servings)
        // Salt and olive oil (staples) were left out as in stock; the soured-cream garnish went on (X.3).
        assertEquals(2, use.inStockCount)
        assertTrue(runBlocking { c.repository.snapshot() }.itemByKey("cat:salt") == null)
        vm.remove(use)
        await(vm.ui) { it.uses.isEmpty() }
        assertTrue(runBlocking { c.repository.snapshot() }.itemByKey("cat:onion") == null)
    }

    @Test
    fun sameUrlAsksAddAgain() {
        val c = TestContainer.create()
        val url = "https://example.com/chilli"
        val first = ReviewViewModel(c, runBlocking { c.readyJob("2 onions", url = url) })
        await(first.state) { it is ReviewState.Ready }
        first.confirm()
        await(first.state) { it is ReviewState.Added }
        val again = ReviewViewModel(c, runBlocking { c.readyJob("2 onions", url = url) })
        val asked = await(again.state) { it is ReviewState.AlreadyOnList } as ReviewState.AlreadyOnList
        assertEquals("Weeknight chilli", asked.title)
        again.addAgain()
        await(again.state) { it is ReviewState.Ready }
        again.confirm()
        await(again.state) { it is ReviewState.Added }
        val l = runBlocking { c.repository.snapshot() }
        assertEquals(com.robert4lyf.hypershop.core.model.Rational.of(4), l.total(l.itemByKey("cat:onion")!!.id).parts["count"])
    }

    @Test
    fun aTypedRecipeIsReviewedLikeAShare() {
        val c = TestContainer.create()
        val vm = RecipesViewModel(c).shown()
        vm.addManual("  Gran's soup ", 6, "2 onions\n\n400 g chopped tomatoes\n")
        val review = ReviewViewModel(c, nextReview(vm))
        val ready = await(review.state) { it is ReviewState.Ready } as ReviewState.Ready
        assertEquals("Gran's soup", ready.ui.title)
        assertEquals(6, ready.ui.servings)
        assertEquals(setOf("cat:onion", "cat:chopped_tomatoes"), ready.ui.aisles.flatMap { it.second }.map { it.key }.toSet())
        review.confirm()
        await(review.state) { it is ReviewState.Added }
        assertEquals("Gran's soup", await(vm.ui) { it.uses.isNotEmpty() }.uses.single().title)
    }
}
