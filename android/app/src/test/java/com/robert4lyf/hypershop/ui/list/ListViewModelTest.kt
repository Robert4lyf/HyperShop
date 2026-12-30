package com.robert4lyf.hypershop.ui.list

import android.os.Looper
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.core.model.Rational
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.settings.ListView
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.testutil.await
import com.robert4lyf.hypershop.testutil.readyJob
import com.robert4lyf.hypershop.ui.common.UiMessage
import com.robert4lyf.hypershop.ui.review.ReviewState
import com.robert4lyf.hypershop.ui.review.ReviewViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Adds lines through the real review flow. */
internal fun AppContainer.add(vararg lines: String) {
    val vm = ReviewViewModel(this, runBlocking { readyJob(*lines) })
    await(vm.state) { it is ReviewState.Ready }
    vm.confirm()
    await(vm.state) { it is ReviewState.Added }
}

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ListViewModelTest {
    private val models = java.util.concurrent.CopyOnWriteArrayList<androidx.lifecycle.ViewModel>()

    private fun <T : androidx.lifecycle.ViewModel> tracked(vm: T): T = vm.also { models += it }

    /** A view model's flows run on after a test (Eagerly); stop them, and let a read in flight finish, before the next. */
    @org.junit.After
    fun stopModels() {
        for (vm in models) vm.viewModelScope.cancel()
        Thread.sleep(300)
    }

    private fun ListUi.row(name: String) = aisles.flatMap { it.second }.first { it.name == name }

    private fun nextMessage(vm: ListViewModel): UiMessage {
        var m: UiMessage? = null
        val job = CoroutineScope(Dispatchers.Main).launch { m = vm.events.first() }
        val end = System.currentTimeMillis() + 5000
        while (m == null && System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        job.cancel()
        return m ?: throw AssertionError("no message")
    }

    @Test
    fun groupsKeepTogetherInEveryView() {
        val c = TestContainer.create()
        c.add("1 lemon", "2 onions", "1 bunch basil", "1 carrot")
        val vm = tracked(ListViewModel(c))
        // X.9: store order too, so the herbs are not split by what was added between them.
        val standard = await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        assertEquals(listOf("onion", "carrot", "basil", "lemon"), standard.aisles.single().second.map { it.name })
        // Each row carries its group; the screen labels them when an aisle has more than one (cut 5 of the review).
        assertEquals(listOf("Vegetables", "Vegetables", "Herbs", "Fruit"), standard.aisles.single().second.map { it.group })
    }

    @Test
    fun anArrangementIsKeptForTheNextTrip() {
        val c = TestContainer.create()
        c.add("2 onions", "1 carrot", "1 bunch basil", "1 bunch dill", "1 lemon")
        val vm = tracked(ListViewModel(c))

        fun names(u: ListUi) = u.aisles.flatMap { it.second }.map { it.name }
        var ui = await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        assertEquals(listOf("onion", "carrot", "basil", "dill", "lemon"), names(ui))
        vm.arrange(true)
        ui = await(vm.ui) { it.arranging }
        // Dill above basil, then the herbs above the vegetables.
        vm.moveItem(ui.row("dill"), -1)
        ui = await(vm.ui) { names(it) == listOf("onion", "carrot", "dill", "basil", "lemon") }
        vm.moveGroup(AisleCode.PRODUCE, "Herbs", -1)
        await(vm.ui) { names(it) == listOf("dill", "basil", "onion", "carrot", "lemon") }
        vm.arrange(false)
        await(vm.ui) { !it.arranging }
        // Next trip: everything bought and finished, then the same things added again in another order.
        runBlocking {
            for (r in vm.ui.value.aisles.single().second) c.repository.toggle(r.id)
            c.repository.finishShopping()
        }
        c.add("1 lemon", "1 bunch basil", "1 carrot", "1 bunch dill", "1 bunch mint")
        // Mint is new to the arrangement: it follows the arranged herbs.
        await(vm.ui) { names(it) == listOf("dill", "basil", "mint", "carrot", "lemon") }
    }

    /** A tick moves nothing: the order shown is the order saved, and a move past something bought is seen. */
    @Test
    fun arrangingWithSomethingBoughtSavesTheOrderShown() {
        val c = TestContainer.create()
        c.add("2 onions", "4 potatoes", "3 carrots")
        val vm = tracked(ListViewModel(c))

        fun names(u: ListUi) = u.aisles.single().second.map { it.name }
        var ui = await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        runBlocking { c.repository.toggle(ui.row("onion").id) }
        ui = await(vm.ui) { it.row("onion").state == TickState.DONE }
        assertEquals("ticked, and still where it was", listOf("onion", "potato", "carrot"), names(ui))
        vm.arrange(true)
        ui = await(vm.ui) { it.arranging }
        assertEquals(listOf("onion", "potato", "carrot"), names(ui))
        vm.moveItemToEnd(ui.row("potato"), top = false)
        ui = await(vm.ui) { names(it) == listOf("onion", "carrot", "potato") }
        vm.moveItem(ui.row("carrot"), -1)
        await(vm.ui) { names(it) == listOf("carrot", "onion", "potato") }
        vm.arrange(false)
        ui = await(vm.ui) { !it.arranging }
        assertEquals(listOf("carrot", "onion", "potato"), names(ui))
    }

    @Test
    fun byRecipeGivesEachRecipeACardThenSharedThenByHand() {
        val c = TestContainer.create()
        c.add("2 onions", "500g beef mince", "1 carrot")
        val dal = ReviewViewModel(c, runBlocking { c.readyJob("1 onion", "200g red lentils", title = "Red lentil dal") })
        await(dal.state) { it is ReviewState.Ready }
        dal.confirm()
        await(dal.state) { it is ReviewState.Added }
        val vm = tracked(ListViewModel(c))
        vm.addTyped("milk")
        await(vm.ui) { u -> u.aisles.flatMap { it.second }.any { it.name == "milk" } }
        vm.setView(ListView.RECIPE)
        val ui = await(vm.ui) { it.view == ListView.RECIPE && it.recipes.size == 4 }
        assertEquals(
            listOf("Weeknight chilli", "Red lentil dal", "In more than one recipe", "Miscellaneous"),
            ui.recipes.map { it.title },
        )
        // Within a card, walking order: produce before meat.
        assertEquals(listOf("carrot", "beef mince"), ui.recipes[0].rows.map { it.name })
        assertEquals(listOf("red lentils"), ui.recipes[1].rows.map { it.name })
        // The card names the recipe, so its rows don't; a shared row names both.
        assertNull(ui.recipes[0].rows.first().from)
        assertEquals("onion", ui.recipes[2].rows.single().name)
        assertEquals("Weeknight chilli, Red lentil dal", ui.recipes[2].rows.single().from)
        assertEquals(listOf("milk"), ui.recipes[3].rows.map { it.name })
        // The other views carry no recipe cards.
        vm.setView(ListView.STORE)
        assertTrue(await(vm.ui) { it.view == ListView.STORE }.recipes.isEmpty())
    }

    @Test
    fun groupedByAisleInStoreOrderAndATickMovesNothing() {
        val c = TestContainer.create()
        c.add("2 onions", "1 carrot", "500g beef mince", "1 tsp ground cumin")
        val vm = tracked(ListViewModel(c))
        var ui = await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        assertEquals(listOf(AisleCode.PRODUCE, AisleCode.MEAT_FISH, AisleCode.SPICES_CONDIMENTS), ui.aisles.map { it.first })
        assertEquals(listOf("onion", "carrot"), ui.aisles.first().second.map { it.name })
        assertEquals("2 onions", ui.row("onion").main)
        // Each came from the one recipe, so the row says so.
        assertEquals("Weeknight chilli", ui.row("onion").from)
        vm.toggle(ui.row("onion"))
        ui = await(vm.ui) { it.row("onion").state == TickState.DONE }
        // Under the finger that may untick it, until the screen puts it under "Bought".
        assertEquals(listOf("onion", "carrot"), ui.aisles.first().second.map { it.name })
        assertEquals(3, ui.left)
    }

    @Test
    fun swipingARowTakesOffOnlyWhatIsUnboughtWithUndo() {
        // Step AD.10: a recipe's onions, 2 bought and 1 more since: removing the row takes off the 1, the 2 stay bought.
        val c = TestContainer.create()
        c.add("2 onions", "3 carrots")
        val vm = tracked(ListViewModel(c))
        var ui = await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        vm.toggle(ui.row("onion"))
        await(vm.ui) { it.row("onion").state == TickState.DONE }
        c.add("1 onion")
        ui = await(vm.ui) { it.row("onion").state == TickState.PARTIAL }
        val rev = runBlocking { c.repository.snapshot() }.listRev
        vm.removeRow(ui.row("onion").id, "onion")
        ui = await(vm.ui) { it.row("onion").state == TickState.DONE }
        assertEquals("2 onions", ui.row("onion").main)
        val l = runBlocking { c.repository.snapshot() }
        assertEquals(com.robert4lyf.hypershop.core.model.Rational.of(2), l.purchased(l.itemByKey("cat:onion")!!.id).parts.values.single())
        assertTrue("the watch hears of it", l.listRev > rev)
        val msg = nextMessage(vm)
        assertEquals("Onion: the rest taken off, what's bought stays", msg.text)
        runBlocking { msg.undo!!() }
        await(vm.ui) { it.row("onion").state == TickState.PARTIAL }
        // Nothing of the carrots bought: the row goes, and Undo brings it back.
        vm.removeRow(ui.row("carrot").id, "carrot")
        await(vm.ui) { u -> u.aisles.flatMap { it.second }.none { it.name == "carrot" } }
    }

    @Test
    fun tickUndoAndPartial() {
        val c = TestContainer.create()
        c.add("2 onions")
        val vm = tracked(ListViewModel(c))
        val ui = await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        // A tick is quiet; tapping again is the undo.
        vm.toggle(ui.row("onion"))
        val done = await(vm.ui) { it.row("onion").state == TickState.DONE }
        vm.toggle(done.row("onion"))
        await(vm.ui) { it.row("onion").state == TickState.OPEN }
        vm.toggle(ui.row("onion"))
        await(vm.ui) { it.row("onion").state == TickState.DONE }
        c.add("1 onion")
        val partial = await(vm.ui) { it.row("onion").state == TickState.PARTIAL }
        assertEquals("1 more onion", partial.row("onion").main)
        assertEquals("2 already bought", partial.row("onion").sub)
    }

    @Test
    fun deleteFinishAndClearAllUndo() {
        val c = TestContainer.create()
        c.add("2 onions", "1 carrot")
        val vm = tracked(ListViewModel(c))
        var ui = await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        ui.row("carrot").let { vm.delete(it.id, it.name) }
        var m = nextMessage(vm)
        await(vm.ui) { u -> u.aisles.flatMap { it.second }.none { it.name == "carrot" } }
        runBlocking { m.undo!!() }
        ui = await(vm.ui) { u -> u.aisles.flatMap { it.second }.any { it.name == "carrot" } }
        vm.toggle(ui.row("onion"))
        await(vm.ui) { it.doneCount == 1 }
        vm.finishShopping()
        m = nextMessage(vm)
        assertEquals("Shopping finished: 1 bought · 1 to buy", m.text)
        await(vm.ui) { it.left == 1 && it.doneCount == 0 }
        vm.clearAll()
        m = nextMessage(vm)
        await(vm.ui) { it.isEmpty }
        runBlocking { m.undo!!() }
        await(vm.ui) { it.left == 1 }
        assertTrue(runBlocking { withTimeout(1000) { c.repository.snapshot() } }.liveItems.size == 1)
    }

    @Test
    fun typedItemsMultiLinePasteAndPlusOne() {
        val c = TestContainer.create()
        val vm = tracked(ListViewModel(c))
        await(vm.ui) { it.isEmpty }
        vm.addTyped("2 onions")
        // Step AB: every hand add says where it went, with Undo; the row is lit for a moment.
        val first = nextMessage(vm)
        assertEquals("Added to Produce", first.text)
        await(vm.ui) { it.aisles.isNotEmpty() && it.row("onion").main == "2 onions" }
        assertEquals(setOf(vm.ui.value.row("onion").id), vm.flash.value)
        vm.addTyped("milk\n\n6 eggs\n")
        // A paste: one message for all of it.
        val paste = nextMessage(vm)
        assertEquals("Added 2 items", paste.text)
        await(vm.ui) { u -> u.aisles.flatMap { it.second }.size == 3 }
        // Typed by hand: no recipe to name.
        assertNull(await(vm.ui) { it.aisles.isNotEmpty() }.row("onion").from)
        // Already on the list: nothing is doubled; the message offers the typed amount, one tap away. Two quick
        // Enters are read against the list as it is, not as last shown (review B.17): the second is the duplicate.
        vm.addTyped("bread")
        vm.addTyped("bread")
        assertEquals("Added to Bakery", nextMessage(vm).text)
        assertEquals("Bread is already on your list", nextMessage(vm).text)
        await(vm.ui) { u -> u.aisles.flatMap { it.second }.count { it.name == "bread" } == 1 }
        vm.addTyped("1 onion")
        val asked = nextMessage(vm)
        assertEquals("Onion is already on your list", asked.text)
        assertEquals("Add 1", asked.action)
        assertEquals("2 onions", vm.ui.value.row("onion").main)
        runBlocking { asked.undo!!.invoke() }
        await(vm.ui) { it.row("onion").main == "3 onions" }
        // What happened, in words, with its own Undo.
        val now = nextMessage(vm)
        assertEquals("Onion: now 3 onions on your list", now.text)
        vm.addTyped("onion")
        assertEquals("Add 1 more", nextMessage(vm).action)
        assertEquals("3 onions", vm.ui.value.row("onion").main)
        runBlocking { now.undo!!.invoke() }
        await(vm.ui) { it.row("onion").main == "2 onions" }
        // The paste's Undo takes back both its rows.
        runBlocking { paste.undo!!.invoke() }
        await(vm.ui) { u -> u.aisles.flatMap { it.second }.map { it.name }.toSet() == setOf("onion", "bread") }
    }

    /** [hunt-23] A save whose ingredient file couldn't be written, its sheet shut: the next change to that item is saved, not just called "Saved". */
    @Test
    fun aSaveAfterOneThatCouldNotBeFiledIsStillSaved() {
        val c = TestContainer.create()
        val vm = tracked(ListViewModel(c))
        vm.addTyped("2 onions")
        val onion = await(vm.ui) { it.aisles.isNotEmpty() }.row("onion")
        vm.openItem(onion.id)
        await(vm.sheet) { it?.id == onion.id }
        val file = java.io.File(c.context.filesDir, "library/edits.json")
        file.parentFile!!.mkdirs()
        val obstruction = java.io.File(file.parentFile, file.name + ".tmp")
        assertTrue(obstruction.mkdir())
        vm.saveItem(onion.id, ItemChanges(groupChanged = true, group = "Salad"))
        await(vm.sheet) { it?.saving == false && it.saveError != null }
        assertTrue(obstruction.delete())
        vm.closeItem()
        vm.openItem(onion.id)
        await(vm.sheet) { it?.id == onion.id && !it.saving }
        assertTrue(vm.saveItem(onion.id, ItemChanges(amount = "5")))
        await(vm.ui) { it.row("onion").main == "5 onions" }
    }

    @Test
    fun lemonAndLimeJuiceTypedInAreTheFruitBottledOrNot() {
        val c = TestContainer.create()
        val vm = tracked(ListViewModel(c))
        await(vm.ui) { it.isEmpty }
        vm.addTyped("4 tbsp lime juice")
        assertEquals("2 limes", await(vm.ui) { it.aisles.isNotEmpty() }.row("lime").main)
        vm.addTyped("bottled lemon juice")
        assertEquals("1 lemon", await(vm.ui) { u -> u.aisles.flatMap { it.second }.size == 2 }.row("lemon").main)
        assertTrue(vm.suggestions("lemon j").isEmpty() && vm.suggestions("lime j").isEmpty())
    }

    @Test
    fun suggestionsSkipTheAmountAndKeepItWhenPicked() {
        val c = TestContainer.create()
        val vm = tracked(ListViewModel(c))
        await(vm.ui) { it.isEmpty }
        assertTrue(vm.suggestions("2 oni").contains("onion"))
        assertTrue(vm.suggestions("200 g oni").contains("onion"))
        vm.addSuggested("2 oni", "onion")
        assertEquals("2 onions", await(vm.ui) { it.aisles.isNotEmpty() }.row("onion").main)
        vm.addSuggested("cor", "coriander")
        // W.2: no amount is still something to buy, in the way it is bought.
        assertEquals("1 pack coriander", await(vm.ui) { u -> u.aisles.flatMap { it.second }.size == 2 }.row("coriander").main)
    }

    @Test
    fun suggestionsSampleAndShareText() {
        val c = TestContainer.create()
        val vm = tracked(ListViewModel(c))
        await(vm.ui) { it.isEmpty }
        assertTrue(vm.suggestions("o").isEmpty())
        assertTrue(vm.suggestions("oni").contains("onion"))
        vm.addSample()
        val ui = await(vm.ui) { u -> u.aisles.flatMap { it.second }.size == ListViewModel.SAMPLE.size }
        vm.toggle(ui.row("egg"))
        await(vm.ui) { it.row("egg").state == TickState.DONE }
        val text = vm.shareText()
        assertTrue(text, text.startsWith("Shopping list\n\nProduce\n- 2 onions"))
        assertTrue(text, !text.contains("egg"))
        assertEquals("onion", vm.suggestions("on").first())
    }

    @Test
    fun aLinkInAddItemIsImportedNeverAddedAsAnItem() {
        // Step AD.9: a single https link typed or pasted is queued as an import and its review opens, as "Paste a link"
        // does (tracking stripped); text with a link among other lines adds the others and queues the link.
        val c = TestContainer.create()
        val vm = tracked(ListViewModel(c))
        await(vm.ui) { it.loaded }
        vm.addTyped("https://recipes.example/soup?utm_source=ig")
        val first = await(c.pendingReviews) { it.size == 1 }.single()
        assertEquals("https://recipes.example/soup", runBlocking { c.importJobs.get(first) }!!.input.url)
        vm.addTyped("milk\nhttps://recipes.example/stew\nbread")
        val both = await(c.pendingReviews) { it.size == 2 }
        assertEquals("https://recipes.example/stew", runBlocking { c.importJobs.get(both.last()) }!!.input.url)
        val names = await(vm.ui) { it.aisles.flatMap { a -> a.second }.size == 2 }.aisles.flatMap { it.second }.map { it.name }
        assertEquals(setOf("milk", "bread"), names.toSet())
        assertTrue(names.none { "http" in it || "example" in it })
    }

    @Test
    fun theSheetShowsEachRecipesOwnLineAndABreakdownOnlyOnceSomethingIsBought() {
        val c = TestContainer.create()
        c.add("2 onions, finely chopped")
        val vm = tracked(ListViewModel(c))
        var ui = await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        vm.openItem(ui.row("onion").id)
        var sheet = await(vm.sheet) { it != null }!!
        assertEquals(listOf(listOf("2 onions, finely chopped")), sheet.sources.map { it.lines })
        // Nothing bought, nothing at home: "Buy 2" says it all ("Bought 0 · Buy 0 / see requirement" said nothing).
        assertEquals("", sheet.explanation)
        vm.closeItem()
        vm.toggle(ui.row("onion"))
        await(vm.ui) { it.row("onion").state == TickState.DONE }
        c.add("1 onion")
        ui = await(vm.ui) { it.row("onion").state == TickState.PARTIAL }
        vm.openItem(ui.row("onion").id)
        sheet = await(vm.sheet) { it != null && it.sources.size == 2 }!!
        assertEquals(listOf(listOf("2 onions, finely chopped"), listOf("1 onion")), sheet.sources.map { it.lines })
        assertEquals("Needed 3 · Bought 2", sheet.explanation)
    }

    @Test
    fun itemSheetTotalsSourcesEditAndMove() {
        val c = TestContainer.create()
        c.add("2 onions", "200g onions")
        val vm = tracked(ListViewModel(c))
        val ui = await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        vm.openItem(ui.row("onion").id)
        val sheet = await(vm.sheet) { it != null }!!
        assertTrue(!sheet.done)
        assertEquals(listOf("2", "200g"), sheet.totals)
        assertEquals(listOf("Weeknight chilli" to "2 + 200g"), sheet.sources.map { it.title to it.amount })
        assertEquals(AisleCode.PRODUCE, sheet.aisle)
        // Step AC: two kinds of amount: the field opens on the one bought by (the count), the other said in words.
        assertEquals("2", sheet.amount)
        assertEquals("200g", sheet.amountRest)
        assertTrue(!vm.saveItem(sheet.id, ItemChanges(amount = "lots")))
        assertTrue(vm.saveItem(sheet.id, ItemChanges(amount = "5")))
        // The 200 g is kept as it was: the form edited the count only ("5 + 200g", shown as about 7 onions).
        await(vm.ui) { it.row("onion").sub?.startsWith("5 + 200g") == true }
        val onion = runBlocking { c.repository.snapshot() }.let { l -> l.total(l.itemByKey("cat:onion")!!.id) }
        assertEquals(2, onion.parts.size)
        vm.saveItem(sheet.id, ItemChanges(aisle = AisleCode.TINS_JARS, alwaysAisle = false))
        await(vm.ui) { it.row("onion").aisle == AisleCode.TINS_JARS }
    }

    @Test
    fun saveRenamesSetsTheUnitMovesAndFilesTheCategoryInOneGo() {
        val c = TestContainer.create()
        c.add("2 onions", "1 carrot")
        val vm = tracked(ListViewModel(c))
        val ui = await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        vm.openItem(ui.row("carrot").id)
        val sheet = await(vm.sheet) { it != null }!!
        assertEquals("1", sheet.amount)
        assertTrue(sheet.groups.getValue(AisleCode.PRODUCE).isNotEmpty())
        val changes =
            ItemChanges(
                name = "dragon fruit",
                amount = "2 packet",
                aisle = AisleCode.FROZEN,
                alwaysAisle = true,
                groupChanged = true,
                group = "Exotic",
            )
        assertTrue(vm.saveItem(sheet.id, changes))
        assertEquals("Saved", nextMessage(vm).text)
        val row =
            await(
                vm.ui,
            ) { u -> u.aisles.flatMap { it.second }.any { it.name == "dragon fruit" && it.group == "Exotic" } }.row("dragon fruit")
        assertEquals(AisleCode.FROZEN, row.aisle)
        assertTrue(row.main, row.main.startsWith("2 packet"))
        assertNull(vm.sheet.value)
        // The category is the ingredient's: an onion filed under one keeps it on the next list.
        vm.openItem(ui.row("onion").id)
        val onion = await(vm.sheet) { it?.name == "onion" }!!
        vm.saveItem(onion.id, ItemChanges(groupChanged = true, group = "Salad"))
        await(vm.ui) { it.row("onion").group == "Salad" }
        assertEquals("Salad", c.catalog.lookup("onion")!!.group)
    }

    @Test
    fun aRenameKeepsTheNameTypedWhereTheCatalogueFilesItUnderTheSameEntry() {
        // From the phone: "chicken stock cubes" is the catalogue's "stock cubes", so renaming to it changed nothing.
        val c = TestContainer.create()
        c.add("2 chicken stock cubes", "1 carrot")
        val vm = tracked(ListViewModel(c))
        val ui = await(vm.ui) { it.loaded && it.aisles.flatMap { a -> a.second }.size == 2 }
        val cubes = ui.row("stock cubes")
        // Only a rename onto another row is asked about.
        assertEquals(null, vm.mergesWith(cubes.id, "chicken stock cubes"))
        assertEquals("carrot", vm.mergesWith(cubes.id, "carrots"))
        vm.saveItem(cubes.id, ItemChanges(name = "Chicken stock cubes"))
        assertEquals("Saved", nextMessage(vm).text)
        val after = await(vm.ui) { u -> u.aisles.flatMap { it.second }.any { it.name == "chicken stock cubes" } }
        // The row says the name as typed, not the catalogue's plural; it is still the same item.
        assertEquals(cubes.id, after.row("chicken stock cubes").id)
        assertTrue(after.row("chicken stock cubes").main.endsWith("chicken stock cubes"))
        vm.openItem(cubes.id)
        assertEquals("chicken stock cubes", await(vm.sheet) { it != null }!!.name)
    }

    @Test
    fun whatAnItemIsSoldInIsPutRightAndRemembered() {
        // From the phone: "1 tin chipotle paste" stayed a tin whatever it was called.
        val c = TestContainer.create()
        c.add("2 tsp harissa", "2 onions")
        val vm = tracked(ListViewModel(c))
        val ui = await(vm.ui) { it.loaded && it.aisles.flatMap { a -> a.second }.size == 2 }
        assertEquals("1 jar harissa", ui.row("harissa").main)
        // A counted thing names no container, so there is none to put right.
        vm.openItem(ui.row("onion").id)
        assertEquals(null, await(vm.sheet) { it?.name == "onion" }!!.soldIn)
        vm.openItem(ui.row("harissa").id)
        assertEquals("jar", await(vm.sheet) { it?.name == "harissa" }!!.soldIn)
        vm.saveItem(ui.row("harissa").id, ItemChanges(soldIn = "tube"))
        assertEquals("Saved", nextMessage(vm).text)
        val row = await(vm.ui) { u -> u.aisles.flatMap { it.second }.any { it.main == "1 tube harissa" } }.row("harissa")
        // The recipe's amount is still there: only the container changed.
        assertEquals("2tsp needed", row.sub)
        assertEquals("tube", c.catalog.byId.getValue("harissa").shoppingUnit)
    }

    /**
     * A routine write failure: a share of [item] (any item when null) is refused until this is called with `on` false,
     * and the whole write with it (one transaction).
     */
    private fun failWrites(
        c: AppContainer,
        on: Boolean,
        item: String? = null,
    ) {
        val only = item?.let { " WHEN NEW.itemId IN (SELECT id FROM Item WHERE displayName = '$it')" }.orEmpty()
        val sql =
            if (on) {
                "CREATE TRIGGER fail_add BEFORE INSERT ON Contribution$only BEGIN SELECT RAISE(ABORT, 'database or disk is full'); END"
            } else {
                "DROP TRIGGER IF EXISTS fail_add"
            }
        c.db.openHelper.writableDatabase.execSQL(sql)
    }

    @Test
    fun aFailedAddKeepsWhatWasTypedAndTryAgainAddsItOnce() {
        val c = TestContainer.create()
        val vm = tracked(ListViewModel(c))
        await(vm.ui) { it.loaded }
        failWrites(c, true)
        vm.addTyped("2 lemons")
        // Said, with what was typed and a way to add it again; not a crash, not "added".
        val failed = nextMessage(vm)
        assertTrue(failed.text, failed.text.startsWith("Couldn't add “2 lemons”"))
        assertEquals("Try again", failed.action)
        assertTrue(runBlocking { c.repository.snapshot() }.liveItems.isEmpty())

        failWrites(c, false)
        runBlocking { failed.undo!!() }
        val l = runBlocking { c.repository.snapshot() }
        assertEquals(listOf("lemon"), l.liveItems.map { it.displayName })
        assertEquals(Rational.of(2), l.total(l.liveItems.single().id).parts.values.single())
    }

    @Test
    fun aPasteThatFailsPartwayKeepsTheRestAndNeverRepeatsALine() {
        val c = TestContainer.create()
        val vm = tracked(ListViewModel(c))
        await(vm.ui) { it.loaded }
        // The second line's write is refused: the first is on the list, the other two wait.
        failWrites(c, true, item = "milk")
        vm.addTyped("2 onions\nmilk\n3 eggs")
        val failed = nextMessage(vm)
        assertTrue(failed.text, failed.text.startsWith("Added 1. Couldn't add “milk” and 1 more"))
        assertEquals(listOf("onion"), runBlocking { c.repository.snapshot() }.liveItems.map { it.displayName })

        failWrites(c, false)
        runBlocking { failed.undo!!() }
        val l = runBlocking { c.repository.snapshot() }
        assertEquals(setOf("onion", "milk", "egg"), l.liveItems.map { it.displayName }.toSet())
        // The onions that went on before the failure are not added again.
        assertEquals(Rational.of(2), l.total(l.itemByKey("cat:onion")!!.id).parts.values.single())
    }

    @Test
    fun aRenameKeepsTheAisleTheFormShowed() {
        val c = TestContainer.create()
        c.add("2 onions")
        val vm = tracked(ListViewModel(c))
        val ui = await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        vm.saveItem(ui.row("onion").id, ItemChanges(name = "grelots"))
        assertEquals("Saved", nextMessage(vm).text)
        val item = runBlocking { c.repository.snapshot() }.liveItems.single()
        assertEquals("grelots" to AisleCode.PRODUCE, item.displayName to item.aisle)
    }

    @Test
    fun theSheetShowsATickTheListHasNotDrawnYet() {
        val c = TestContainer.create()
        c.add("2 onions")
        val vm = tracked(ListViewModel(c))
        val ui = await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        // Ticked straight in the repository: the list on screen still shows the row open.
        runBlocking { c.repository.tick(ui.row("onion").id) }
        vm.openItem(ui.row("onion").id)
        assertTrue(await(vm.sheet) { it != null }!!.done)
    }

    @Test
    fun finishCountsATickNotYetOnScreen() {
        val c = TestContainer.create()
        c.add("2 onions", "1 carrot")
        val vm = tracked(ListViewModel(c))
        val ui = await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        // Straight after the tick: the screen may not show it yet; the count comes from the write.
        runBlocking { c.repository.tick(ui.row("onion").id) }
        vm.finishShopping()
        assertEquals("Shopping finished: 1 bought · 1 to buy", nextMessage(vm).text)
    }

    @Test
    fun theLastItemOpenedWinsAndCloseStaysClosed() {
        val c = TestContainer.create()
        c.add("2 onions", "1 carrot")
        val vm = tracked(ListViewModel(c))
        val ui = await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        val onion = ui.row("onion").id
        val carrot = ui.row("carrot").id
        vm.openItem(onion)
        vm.openItem(carrot)
        assertEquals(carrot, await(vm.sheet) { it != null }!!.id)
        settle()
        assertEquals(carrot, vm.sheet.value?.id)
        // Closed while loading: stays closed.
        vm.openItem(onion)
        vm.closeItem()
        settle()
        assertNull(vm.sheet.value)
        // A move made from the onion's sheet doesn't close the carrot's, opened since.
        vm.openItem(onion)
        await(vm.sheet) { it?.id == onion }
        vm.saveItem(onion, ItemChanges(aisle = AisleCode.TINS_JARS, alwaysAisle = false))
        vm.openItem(carrot)
        await(vm.ui) { it.row("onion").aisle == AisleCode.TINS_JARS }
        settle()
        assertEquals(carrot, vm.sheet.value?.id)
    }

    @Test
    fun ticksAndFinishWorkOnTheOneListAndANewViewModelSeesTheSameTicks() {
        // Step Z: there is no shopping mode; the list ticks and finishes, and a restart keeps every tick.
        val c = TestContainer.create()
        c.add("2 onions", "1 carrot", "500g beef mince")
        val vm = tracked(ListViewModel(c))
        var ui = await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        vm.toggle(ui.row("onion"))
        vm.toggle(ui.row("carrot"))
        ui = await(vm.ui) { it.doneCount == 2 }
        assertEquals(TickState.DONE, ui.row("onion").state)
        val again = tracked(ListViewModel(c))
        await(again.ui) { it.loaded && it.doneCount == 2 }
        again.finishShopping()
        assertEquals("Shopping finished: 2 bought · 1 to buy", nextMessage(again).text)
        // Missing 3: the unbought row is asked about once; "Keep" leaves it for the next trip.
        assertEquals(1, await(again.carryOver) { it != null })
        again.keepLeftovers()
        assertEquals(null, again.carryOver.value)
        val after = await(again.ui) { it.doneCount == 0 && it.left == 1 }
        again.toggle(after.row("beef mince"))
        again.finishShopping()
        await(again.ui) { it.isEmpty }
        again.addTyped("milk")
        await(again.ui) { it.aisles.isNotEmpty() }
    }

    @Test
    fun cantFindItSetsTheItemAsideForThisTripWithUndoAndFoundItTakesItBack() {
        val c = TestContainer.create()
        c.add("2 onions", "1 carrot")
        val vm = tracked(ListViewModel(c))
        val ui = await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        val onion = ui.row("onion")
        vm.openItem(onion.id)
        assertTrue(!await(vm.sheet) { it?.id == onion.id }!!.unavailable)
        vm.cantFind(onion.id, onion.name)
        await(vm.ui) { it.row("onion").unavailable && it.left == 1 && it.unavailable == 1 }
        assertEquals(null, vm.sheet.value)
        val m = nextMessage(vm)
        assertEquals("Onion set aside for next time", m.text)
        runBlocking { m.undo!!.invoke() }
        await(vm.ui) { !it.row("onion").unavailable }
        vm.cantFind(onion.id, onion.name)
        await(vm.ui) { it.row("onion").unavailable }
        vm.openItem(onion.id)
        assertTrue(await(vm.sheet) { it?.id == onion.id }!!.unavailable)
        vm.found(onion.id)
        await(vm.ui) { !it.row("onion").unavailable && it.left == 2 }
    }

    /** Lets everything queued run: the main looper, and Room and background work. */
    private fun settle() {
        repeat(20) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    @Test
    fun shoppingAtTheSecondStoreWalksItsOrder() {
        // Missing 4 of the review: the list follows the store picked when the shop starts.
        val c = TestContainer.create()
        c.add("2 onions", "300ml milk")
        val mine = runBlocking { c.repository.aisleOrder(1) }
        runBlocking { c.repository.setAisleOrder(mine.reversed(), 2) }
        val vm = tracked(ListViewModel(c))
        val ui = await(vm.ui) { it.loaded && it.aisles.size == 2 }
        assertTrue(ui.secondStore)
        assertEquals(listOf(AisleCode.PRODUCE, AisleCode.DAIRY_EGGS), ui.aisles.map { it.first })
        runBlocking { c.shopStart.start(2) }
        // The store and its order arrive on separate flows: wait for the order, not the first frame there.
        val walked = listOf(AisleCode.DAIRY_EGGS, AisleCode.PRODUCE)
        val second = await(vm.ui) { it.activeStore == 2L && it.aisles.map { a -> a.first } == walked }
        assertEquals(walked, second.aisles.map { it.first })
    }

    /** Two millilitres more than the label's "2.27 l" made a second bottle. */
    @Test
    fun fourPintsOfMilkAreOneBottle() {
        val c = TestContainer.create()
        c.add("4 pints milk")
        val vm = tracked(ListViewModel(c))
        assertEquals("1 bottle milk", await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }.row("milk").main)
        c.add("4 pints milk")
        await(vm.ui) { it.row("milk").main == "2 bottles milk" }
    }
}
