package com.robert4lyf.hypershop.ui.list

import android.os.Looper
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.merge.Display
import com.robert4lyf.hypershop.core.merge.UnitsSetting
import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.core.sync.WatchMessage
import com.robert4lyf.hypershop.core.sync.WatchOp
import com.robert4lyf.hypershop.importing.ImportInput
import com.robert4lyf.hypershop.importing.ImportResult
import com.robert4lyf.hypershop.settings.ListView
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.testutil.await
import com.robert4lyf.hypershop.testutil.readyJob
import com.robert4lyf.hypershop.ui.common.UiMessage
import com.robert4lyf.hypershop.ui.library.EntryForm
import com.robert4lyf.hypershop.ui.library.LibraryViewModel
import com.robert4lyf.hypershop.ui.review.ReviewState
import com.robert4lyf.hypershop.ui.review.ReviewViewModel
import com.robert4lyf.hypershop.ui.settings.SettingsViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What is on the list, bought, set aside or filed stands, whatever is edited, undone or tapped around it. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ListStandsTest {
    private val c = TestContainer.create()
    private val models = ArrayList<ViewModel>()

    private fun <T : ViewModel> tracked(vm: T): T = vm.also { models += it }

    private fun model(saved: SavedStateHandle = SavedStateHandle()) = tracked(ListViewModel(c, saved))

    @After
    fun stop() {
        for (m in models) m.viewModelScope.cancel()
    }

    private fun until(
        ms: Long = 5_000,
        done: () -> Boolean,
    ): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            if (done()) return true
            Thread.sleep(4)
        }
        return false
    }

    private fun go(j: Job) = check(until { j.isCompleted }) { "never finished" }

    private fun <T> run(b: suspend () -> T): T {
        var r: Result<T>? = null
        CoroutineScope(Dispatchers.Main).launch { r = runCatching { b() } }
        check(until { r != null }) { "never finished" }
        return r!!.getOrThrow()
    }

    private fun message(vm: ListViewModel): UiMessage? {
        var m: UiMessage? = null
        val j = CoroutineScope(Dispatchers.Main).launch { m = vm.events.first() }
        until { m != null }
        j.cancel()
        return m
    }

    private fun save(rv: ReviewViewModel) {
        await(rv.state) { it is ReviewState.Ready }
        rv.confirm()
        await(rv.state) { it is ReviewState.Added }
    }

    private fun recipe(
        title: String,
        vararg lines: String,
    ) = save(tracked(ReviewViewModel(c, runBlocking { c.readyJob(*lines, title = title) })))

    private fun snapshot() = runBlocking { c.repository.snapshot() }

    /** Every row as it reads, whether it is bought, and what is stored. */
    private fun rows(): List<String> {
        val l = snapshot()
        return l.liveItems.map { i ->
            val r = Display.row(l, i, i.catalogId?.let { c.catalog.byId[it] }, UnitsSetting.METRIC)
            "${r.main} / ${r.sub} bought=${l.isDone(i.id)} ${l.total(i.id).parts}"
        }.sorted()
    }

    private fun id(name: String) = snapshot().liveItems.first { it.displayName == name }.id

    private fun parts(name: String) = snapshot().let { l -> l.total(id(name)).parts.mapValues { it.value.toString() } }

    /** Typed one after another; one already on the list has its amount added. */
    private fun add(
        vm: ListViewModel,
        vararg lines: String,
    ) {
        for (t in lines) {
            go(vm.addTyped(t))
            val m = message(vm)!!
            if ("already" !in m.text) continue
            run { m.undo!!() }
            message(vm)
        }
    }

    private fun byRecipe(vm: ListViewModel): ListUi {
        run { c.settings.setListView(ListView.RECIPE) }
        return await(vm.ui) { it.view == ListView.RECIPE && it.recipes.isNotEmpty() }
    }

    private fun edit(
        vm: ListViewModel,
        change: (ReviewViewModel) -> Unit = {},
    ) {
        val card = byRecipe(vm).recipes.single()
        var job: Long? = null
        val j = CoroutineScope(Dispatchers.Main).launch { job = vm.reviews.first() }
        go(vm.editUse(card))
        check(until { job != null }) { "no review opened" }
        j.cancel()
        val rv = tracked(ReviewViewModel(c, job!!))
        await(rv.state) { it is ReviewState.Ready }
        change(rv)
        save(rv)
    }

    private val everything =
        arrayOf(
            "1 pint milk", "1.25kg flour", "1 loaf bread", "3 x 400g tins chopped tomatoes", "1/3 cup sugar", "2 lb potatoes",
            "olive oil", "1 bunch basil", "2 cloves garlic", "1 bulb garlic", "3 tbsp lemon juice", "2 tsp cumin", "1 egg yolk",
            "2 packs tofu", "1 jar pesto", "zorgle", "500g zorgle", "2 slices ham", "2 onions", "200g onions",
        )

    private fun savedUnchanged(bought: Boolean) {
        val vm = model()
        add(vm, *everything)
        if (bought) for (i in snapshot().liveItems) go(vm.toggle(i.id))
        val before = rows()
        edit(vm)
        assertEquals(before, rows())
    }

    @Test
    fun editingWhatWasAddedByHandChangesNothingByItself() = savedUnchanged(bought = false)

    @Test
    fun norWhatWasBoughtOfIt() = savedUnchanged(bought = true)

    /** The hand-added group stands for months: last week's milk, bought and finished, is not this week's. */
    @Test
    fun norWhatWasBoughtOfItOnAnEarlierTrip() {
        val vm = model()
        add(vm, "2 pints milk", "2 onions")
        for (i in snapshot().liveItems) go(vm.toggle(i.id))
        run { c.repository.finishShopping() }
        add(vm, "2 pints milk", "3 onions", "1 carrot")
        go(vm.toggle(id("carrot")))
        val before = rows()
        val finished =
            snapshot().let {
                    l ->
                l.items.values.filter { it.deletedAt != null }.map { it.displayName to l.total(it.id) }.toSet()
            }
        assertEquals(2, finished.size)
        edit(vm)
        assertEquals(before, rows())
        assertEquals(
            finished,
            snapshot().let { l -> l.items.values.filter { it.deletedAt != null }.map { it.displayName to l.total(it.id) }.toSet() },
        )
    }

    /** Said by hand as it is bought: a bag of potatoes, boxes of eggs, sticks of celery, which an edit counts as the same ones. */
    @Test
    fun whatIsTypedIsBoughtAsARecipesLineIs() {
        val vm = model()
        add(vm, "1 bag potatoes", "2 boxes eggs", "2 bottles red wine", "3 stalks celery", "1 bottle lemon juice", "1 bottle lime juice")
        val said = rows().map { it.substringBefore(" /") }.toSet()
        assertEquals(
            setOf("1 bag potatoes", "12 eggs", "2 bottles red wine", "3 sticks celery", "6 lemons", "9 limes"),
            said,
        )
        go(vm.toggle(id("celery")))
        val before = rows()
        edit(vm)
        assertEquals(before, rows())
    }

    private fun swapped(vararg lines: String): ListViewModel {
        val vm = model()
        recipe("Chilli", *lines)
        await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        go(vm.swapItem(id("shallot"), "onion", false))
        message(vm)
        return vm
    }

    private fun withBeans(rv: ReviewViewModel) {
        rv.addLine("1 tin kidney beans")
        await(rv.state) { s -> (s as? ReviewState.Ready)?.ui?.aisles?.sumOf { it.second.size } == 3 }
    }

    /** The recipe's card is the one its last edit made. */
    private fun onScreen(vm: ListViewModel) = await(vm.ui) { ui -> ui.recipes.map { it.key } == snapshot().uses.keys.map { "use-$it" } }

    private fun others() = rows().filterNot { "beans" in it }

    /** Swapped on the list just this time: the recipe says shallots still, and an edit of something else asks for no more. */
    @Test
    fun aSwapStandsThroughAnEditOfItsRecipe() {
        val vm = swapped("4 shallots", "800g beef mince")
        val before = rows()
        edit(vm, ::withBeans)
        assertEquals(before, others())
        onScreen(vm)
        go(vm.toggle(id("onion")))
        val bought = others()
        edit(vm)
        assertEquals(bought, others())
        // The recipe is as it was.
        val use = snapshot().uses.values.single()
        assertEquals(listOf("shallots", "beef mince", "kidney beans"), run { c.repository.editSource(use.id) }!!.lines.map { it.name })
        run { c.repository.rescaleUse(use.id, 8) }
        assertEquals(mapOf("count" to "8"), parts("onion"))
    }

    @Test
    fun soDoesOneBoughtOnATripThatIsOver() {
        val vm = swapped("4 shallots", "800g beef mince")
        go(vm.toggle(id("onion")))
        run { c.repository.finishShopping() }
        val before = rows()
        edit(vm, ::withBeans)
        assertEquals(before, others())
    }

    /** Onto the recipe's own onions; and shallots asked for anew are shallots. */
    @Test
    fun aSwapOntoTheRecipesOwnStandsAndANewLineIsItself() {
        val vm = swapped("4 shallots", "2 onions")
        go(vm.toggle(id("onion")))
        val before = rows()
        edit(vm)
        assertEquals(before, rows())
        onScreen(vm)
        edit(vm) { rv ->
            rv.addLine("1 banana shallot")
            await(rv.state) { s -> (s as? ReviewState.Ready)?.ui?.aisles?.sumOf { it.second.size } == 2 }
        }
        assertEquals(mapOf("count" to "6"), parts("onion"))
        assertEquals(1, snapshot().liveItems.count { it.displayName != "onion" })
    }

    /** Undo of a move puts it back where it was, not last. */
    @Test
    fun undoOfAMovePutsTheItemBackInItsPlace() {
        val vm = model()
        add(vm, "washing up liquid", "bin bags", "kitchen roll")

        fun order() = await(vm.ui) { ui -> ui.aisles.sumOf { it.second.size } == 3 }.aisles.map { (a, r) -> a to r.map { it.name } }
        val before = order()
        val first = snapshot().liveItems.minBy { it.position }
        go(vm.openItem(first.id))
        vm.saveItem(first.id, ItemChanges(aisle = AisleCode.FROZEN))
        val said = message(vm)!!
        assertEquals("Moved to Frozen. HyperShop will remember.", said.text)
        await(vm.ui) { it.aisles.size == 2 }
        run { said.undo!!() }
        await(vm.ui) { it.aisles.size == 1 }
        assertEquals(before, order())
    }

    /** Bought and gone with the trip is not "At home": asking for more of it later is asking for more. */
    @Test
    fun editingARecipeAfterFinishingStillBuysMoreOfWhatWasBought() {
        val vm = model()
        recipe("Chilli", "2 onions", "1 carrot")
        go(vm.toggle(id("onion")))
        run { c.repository.finishShopping() }
        edit(vm)
        assertEquals(listOf("carrot"), snapshot().liveItems.map { it.displayName })
        run { c.repository.rescaleUse(snapshot().uses.keys.single(), 8) }
        assertEquals(mapOf("count" to "2"), parts("onion"))
    }

    /** As in the Add field: a British one. */
    @Test
    fun aPintAddedWhileEditingThemIsAPint() {
        val vm = model()
        add(vm, "2 onions")
        edit(vm) { rv ->
            rv.addLine("1 pint milk")
            await(rv.state) { s -> (s as? ReviewState.Ready)?.ui?.aisles?.sumOf { it.second.size } == 2 }
        }
        assertEquals(mapOf("volume" to "568"), parts("milk"))
    }

    @Test
    fun whatCouldNotBeFoundStillCannotAfterAnEdit() {
        val vm = model()
        recipe("Chilli", "1 pint milk", "2 onions")
        go(vm.cantFind(id("milk"), "milk"))
        edit(vm)
        assertEquals(listOf("milk"), snapshot().let { l -> l.liveItems.filter { l.isUnavailable(it.id) }.map { it.displayName } })
    }

    @Test
    fun aSuggestionKeepsTheAmountAndIsTheItemPicked() {
        val vm = model()
        await(vm.ui) { it.loaded }
        for ((typed, pick) in listOf(
            "1 loaf bre" to "bread",
            "1 bulb gar" to "garlic",
            "16 fl oz doub" to "double cream",
            "2 oni" to "onion",
            "1 1/2 kg pot" to "potato",
            "half a cucum" to "cucumber",
        )) {
            assertTrue("$typed suggests $pick", pick in vm.suggestions(typed))
            go(vm.addSuggested(typed, pick))
            val said = message(vm)!!
            val l = snapshot()
            assertEquals("$typed + $pick", listOf(c.repository.target(pick).mergeKey), l.liveItems.map { it.mergeKey })
            assertTrue("$typed + $pick has an amount", l.total(l.liveItems.single().id).parts.isNotEmpty())
            run { said.undo!!() }
        }
    }

    @Test
    fun addMoreSaysTheAmountInWords() {
        val vm = model()
        for ((line, says) in listOf("1 loaf bread" to "Add 1", "16 fl oz double cream" to "Add 16 fl oz")) {
            go(vm.addTyped(line))
            message(vm)
            go(vm.addTyped(line))
            assertEquals(says, message(vm)!!.action)
        }
    }

    /** The watch ticked it while the sheet was open: "Mark bought" is not "Mark not bought". */
    @Test
    fun markBoughtIsBoughtWhateverTheWatchDid() {
        recipe("Chilli", "2 onions", "1 carrot")
        val vm = model()
        await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        val onion = id("onion")
        go(vm.openItem(onion))
        val sheet = vm.sheet.value!!
        run {
            val op = WatchOp(1, onion.toInt(), true, c.repository.snapshot().listRev.toInt(), 0L)
            c.repository.applyWatch(WatchMessage.Ops(c.repository.listEpoch().toInt(), 1, listOf(op)))
        }
        assertTrue(snapshot().isDone(onion))
        go(vm.setBought(onion, !sheet.done))
        assertTrue(snapshot().isDone(onion))
        go(vm.setBought(onion, false))
        assertTrue(!snapshot().isDone(onion))
        // And not bought twice over.
        go(vm.setBought(onion, false))
        assertTrue(!snapshot().isDone(onion))
    }

    private fun typed(
        item: String,
        amount: String,
        bought: Boolean,
        vararg lines: String,
    ): Map<String, String> {
        recipe("A", *lines)
        val vm = model()
        await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        if (bought) go(vm.toggle(id(item)))
        go(vm.openItem(id(item)))
        vm.saveItem(id(item), ItemChanges(amount = amount))
        assertEquals("Saved", message(vm)?.text)
        return parts(item)
    }

    @Test
    fun aNumberOverTwoKindsIsOfTheOneCounted() =
        assertEquals(
            mapOf("count:tin" to "3", "mass" to "200"),
            typed("chopped tomatoes", "3", false, "2 x 400g tins chopped tomatoes", "200g chopped tomatoes"),
        )

    @Test
    fun soIsItOnceBought() =
        assertEquals(
            mapOf("count:clove" to "4", "mass" to "20"),
            typed("garlic", "4", true, "3 garlic cloves", "20g garlic"),
        )

    /** The sheet says 3 ("2" and a knob); 4 is one more, not a knob more beside them or a knob less. */
    @Test
    fun aNumberOverACountAndAKnobIsOfBoth() =
        assertEquals(mapOf("count:other" to "1", "count" to "3"), typed("ginger", "4", true, "2 ginger", "1 knob of ginger"))

    @Test
    fun aNumberOverAKnobIsKnobs() =
        assertEquals(mapOf("count:other" to "2", "mass" to "50"), typed("ginger", "2", true, "1 knob of ginger", "50g ginger"))

    @Test
    fun aRecipeTakenOffWithSomeBoughtOffersNothingThatCannotBeDone() {
        recipe("Chilli", "2 onions", "500g beef mince", "1 carrot")
        val vm = model()
        val card = byRecipe(vm).recipes.single()
        assertEquals(4, card.servings)
        assertTrue(!card.removed)
        go(vm.toggle(id("onion")))
        go(vm.removeUse(card))
        val left = await(vm.ui) { it.recipes.sumOf { r -> r.rows.size } == 1 }.recipes.single()
        assertEquals("Chilli", left.title)
        assertTrue(left.removed)
    }

    @Test
    fun aRecipeThatSaysNoServingsShowsNone() {
        val lines = listOf("2 onions", "1 carrot")
        val url = "https://example.com/x"
        val result =
            ImportResult(
                url = url,
                title = "Mystery stew",
                servings = null,
                locale = UnitLocale.METRIC,
                method = "TEST",
                lines = c.ruleParser.parseLines(lines),
                rawLines = lines,
            )
        save(tracked(ReviewViewModel(c, runBlocking { c.importJobs.enqueueReady(ImportInput(url, "Mystery stew"), result) })))
        assertNull(byRecipe(model()).recipes.single().servings)
    }

    @Test
    fun aKnobIsOneNotOneOther() {
        recipe("A", "1 knob of ginger")
        val vm = model()
        await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        go(vm.openItem(id("ginger")))
        assertEquals("1", vm.sheet.value!!.amount)
        assertNull(vm.sheet.value!!.amountRest)
        go(vm.toggle(id("ginger")))
        go(vm.openItem(id("ginger")))
        assertTrue(vm.sheet.value!!.explanation, "other" !in vm.sheet.value!!.explanation)
    }

    @Test
    fun aDeletedItemsSheetDoesNotComeBack() {
        recipe("Chilli", "2 onions", "1 carrot")
        val saved = SavedStateHandle()
        val vm = model(saved)
        await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        val onion = id("onion")
        go(vm.openItem(onion))
        assertNotNull(saved.get<Long>("openItem"))
        go(vm.delete(onion, "onion"))
        assertNull(saved.get<Long>("openItem"))
        // Asked for all the same (a list on screen from before): nothing opens.
        go(vm.openItem(onion))
        assertNull(vm.sheet.value)
        assertNull(saved.get<Long>("openItem"))
    }

    /** The question is answered at leisure: the message with Undo went by behind it. */
    @Test
    fun finishCanBeUndoneOnceTheQuestionIsAnswered() {
        val vm = model()
        add(vm, "2 onions", "1 carrot")
        go(vm.cantFind(id("carrot"), "carrot"))
        message(vm)
        go(vm.toggle(id("onion")))
        val before = rows()
        for (keep in listOf(true, false)) {
            go(vm.finishShopping())
            val said = message(vm)!!.text
            assertEquals("Shopping finished: 1 bought · 1 to buy", said)
            if (keep) vm.keepLeftovers() else vm.dropLeftovers()
            assertNull(vm.carryOver.value)
            val again = message(vm)!!
            assertEquals(if (keep) said else "Shopping finished: 1 bought · 1 taken off", again.text)
            assertEquals(if (keep) 1 else 0, snapshot().liveItems.size)
            run { again.undo!!() }
            assertEquals(before, rows())
            assertEquals(1, snapshot().let { l -> l.liveItems.count { l.isUnavailable(it.id) } })
        }
    }

    /** The question can wait days, with a recipe added meanwhile: only what the finish left goes. */
    @Test
    fun takingTheLeftoversOffLeavesWhatWasAddedSince() {
        val vm = model()
        add(vm, "2 onions", "1 carrot", "500 ml milk")
        go(vm.toggle(id("onion")))
        go(vm.finishShopping())
        message(vm)
        recipe("Soup", "3 leeks", "200 ml milk")
        val before = rows()
        vm.dropLeftovers()
        val said = message(vm)!!
        assertEquals("Shopping finished: 1 bought · 2 taken off", said.text)
        assertEquals(listOf("leek" to "3", "milk" to "200"), left())
        run { said.undo!!() }
        assertEquals(before.size + 1, rows().size)
        assertTrue(rows().containsAll(before))
        assertTrue(snapshot().isDone(id("onion")))
    }

    /** [hunt-23] Bought, more of it asked for, and the shop finished with "Remove": nothing of that shop stays on the list. */
    @Test
    fun takingTheLeftoversOffTakesARowPartlyBoughtToo() {
        val vm = model()
        add(vm, "2 onions")
        go(vm.toggle(id("onion")))
        add(vm, "1 onion", "milk")
        go(vm.toggle(id("milk")))
        val before = rows()
        go(vm.finishShopping())
        message(vm)
        vm.dropLeftovers()
        val said = message(vm)!!
        assertEquals("Shopping finished: 1 bought · 1 taken off", said.text)
        assertEquals(emptyList<String>(), rows())
        run { said.undo!!() }
        assertEquals(before, rows())
    }

    /** [hunt-23] Bought and not finished, it is under "Bought": typed again, it is to buy again, not "already on your list". */
    @Test
    fun somethingBoughtAndTypedAgainIsToBuyAgain() {
        val vm = model()
        go(vm.addTyped("milk"))
        message(vm)
        go(vm.toggle(id("milk")))
        assertTrue(snapshot().isDone(id("milk")))
        go(vm.addTyped("milk"))
        val said = message(vm)!!
        assertFalse(said.text, "already" in said.text)
        assertFalse(snapshot().isDone(id("milk")))
        assertEquals(1, snapshot().liveItems.size)
        // Its Undo takes back only what was typed: the milk bought stays bought.
        run { said.undo!!() }
        assertTrue(snapshot().isDone(id("milk")))
    }

    /** [hunt-23] Arranging, then Group by recipe (which has no arranging), and back: the list is the list again. */
    @Test
    fun arrangingEndsWhenTheViewIsGroupedByRecipe() {
        val vm = model()
        add(vm, "2 onions")
        vm.arrange(true)
        await(vm.ui) { it.arranging }
        go(vm.setView(ListView.RECIPE))
        await(vm.ui) { it.view == ListView.RECIPE }
        go(vm.setView(ListView.STORE))
        assertFalse(await(vm.ui) { it.view == ListView.STORE }.arranging)
    }

    @Test
    fun finishingSaysWhatCanBeCooked() {
        recipe("Stew", "2 onions", "1 carrot")
        recipe("Soup", "1 leek")
        val vm = model()
        await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        go(vm.toggle(id("onion")))
        go(vm.toggle(id("leek")))
        go(vm.finishShopping())
        assertEquals("Shopping finished: 2 bought · 1 to buy · 1 recipe ready to cook", message(vm)!!.text)
        vm.dropLeftovers()
        assertEquals("Shopping finished: 2 bought · 1 taken off · 2 recipes ready to cook", message(vm)!!.text)
    }

    private fun left() =
        snapshot().let { l ->
            l.liveItems.map {
                it.displayName to l.total(it.id).parts.values.single().toString()
            }.sortedBy { it.first }
        }

    /** "2 x 250 g" over mince was two of something; of what is bought by the piece it still is. */
    @Test
    fun anAmountTypedAsSoManyOfASizeIsAllOfThem() {
        fun amount(
            item: String,
            line: String,
            amount: String,
        ) = typed(item, amount, false, line).also { run { c.repository.clearAll() } }
        assertEquals(mapOf("mass" to "500"), amount("beef mince", "250g beef mince", "2 x 250 g"))
        assertEquals(mapOf("mass" to "250"), amount("beef mince", "500g beef mince", "250g pack"))
        assertEquals(mapOf("mass" to "4000"), amount("potato", "750g potatoes", "2 x 2kg"))
        assertEquals(mapOf("count" to "2"), amount("chicken breast", "4 chicken breasts", "2 x 150 g"))
    }

    private fun aisleOfAnOnionTyped(): AisleCode {
        val vm = model()
        go(vm.addTyped("2 onions"))
        return snapshot().liveItems.single().aisle
    }

    @Test
    fun resetPutsTheAisleBackAndUndoMovesItAgain() {
        val lib = tracked(LibraryViewModel(c))
        assertEquals(AisleCode.PRODUCE, aisleOfAnOnionTyped())
        assertNull(run { lib.save(lib.form("onion").copy(aisle = AisleCode.BAKERY)) })
        assertEquals(AisleCode.BAKERY, snapshot().liveItems.single().aisle)
        go(lib.reset("onion"))
        assertEquals(AisleCode.PRODUCE, snapshot().liveItems.single().aisle)
        val undo = run { lib.events.first { it.undo != null } }.undo!!
        run { undo() }
        assertEquals(AisleCode.BAKERY, snapshot().liveItems.single().aisle)
        assertEquals(AisleCode.BAKERY, c.repository.target("onion").aisle)
    }

    /** As a version before this one left it: the library's aisle kept as an "always" too. */
    @Test
    fun resetClearsTheAlwaysAnOlderVersionWrote() {
        val lib = tracked(LibraryViewModel(c))
        assertNull(run { lib.save(lib.form("onion").copy(aisle = AisleCode.BAKERY)) })
        run { c.repository.setOverride("cat:onion", AisleCode.BAKERY) }
        go(lib.reset("onion"))
        assertEquals(AisleCode.PRODUCE, aisleOfAnOnionTyped())
        // One of yours to somewhere else is not the library's to clear.
        assertNull(run { lib.save(lib.form("onion").copy(aisle = AisleCode.BAKERY)) })
        run { c.repository.setOverride("cat:onion", AisleCode.FROZEN) }
        go(lib.reset("onion"))
        assertEquals(AisleCode.FROZEN.name, run { c.repository.overrideOf("cat:onion") }?.aisleCode)
    }

    private fun atHome() = run { c.repository.staples() }

    @Test
    fun anIngredientOfYoursDeletedIsStillAtHomeByName() {
        val lib = tracked(LibraryViewModel(c))
        assertNull(run { lib.save(EntryForm(name = "ghee butter mix", alwaysInStock = true)) })
        val id = c.library.edits.value.keys.single()
        go(lib.reset(id))
        assertTrue(atHome().none { "user" in it })
        val settings = tracked(SettingsViewModel(c))
        assertEquals(listOf("ghee butter mix"), await(settings.ui) { it.loaded }.staples.filter { "ghee" in it.lowercase() })
        val undo = run { lib.events.first { it.undo != null } }.undo!!
        run { undo() }
        assertEquals(setOf("cat:$id"), atHome().filter { "ghee" in it }.toSet())
    }

    /** With yours gone its name is the catalogue's cheddar, which nobody said is always at home. */
    @Test
    fun deletedIntoAnotherIngredientItIsNotThatOneAtHome() {
        val name = "extra mature cheddar cheese"
        val cheddar = c.repository.target(name).mergeKey
        assertTrue(cheddar, cheddar.startsWith("cat:"))
        val lib = tracked(LibraryViewModel(c))
        assertNull(run { lib.save(EntryForm(name = name, alwaysInStock = true)) })
        val id = c.library.edits.value.keys.single()
        assertTrue("cat:$id" in atHome())
        go(lib.reset(id))
        assertTrue(atHome().toString(), atHome().none { it == cheddar || "user" in it })
        val undo = run { lib.events.first { it.undo != null } }.undo!!
        run { undo() }
        assertTrue("cat:$id" in atHome())
    }

    /** Partly bought, not found again, and the rest swiped off: bought, and no longer something to look for. */
    @Test
    fun whatIsLeftOfItBoughtIsNotSetAside() {
        recipe("Chilli", "2 onions")
        val vm = model()
        await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        val onion = id("onion")
        go(vm.toggle(onion))
        recipe("Soup", "3 onions")
        go(vm.cantFind(onion, "onion"))
        await(vm.ui) { it.unavailable == 1 }
        go(vm.removeRow(onion, "onion"))
        val ui = await(vm.ui) { it.doneCount == 1 }
        assertEquals(0, ui.unavailable)
        assertEquals(TickState.DONE, ui.aisles.single().second.single().state)
    }

    /** The one not found was swiped off with the rest bought: more of it, wanted later, is to be looked for. */
    @Test
    fun moreOfWhatWasSetAsideIsLookedForAgain() {
        recipe("Chilli", "2 onions")
        val vm = model()
        await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        val onion = id("onion")
        go(vm.toggle(onion))
        recipe("Soup", "3 onions")
        go(vm.cantFind(onion, "onion"))
        message(vm)
        go(vm.removeRow(onion, "onion"))
        val undo = message(vm)!!.undo!!
        assertNull(snapshot().items.getValue(onion).unavailableAt)
        run { undo() }
        assertTrue("as it was before the swipe", snapshot().isUnavailable(onion))
        go(vm.removeRow(onion, "onion"))
        recipe("Pie", "1 onion")
        assertFalse(snapshot().isUnavailable(onion))
    }

    @Test
    fun whatCouldNotBeFoundStillCannotOnceARecipeIsBroughtBack() {
        recipe("Chilli", "2 onions")
        val vm = model()
        await(vm.ui) { it.loaded && it.aisles.isNotEmpty() }
        val onion = id("onion")
        go(vm.toggle(onion))
        val chilli = snapshot().uses.keys.single()
        recipe("Soup", "3 onions")
        go(vm.cantFind(onion, "onion"))
        val gone = run { c.repository.removeUse(snapshot().uses.keys.single { it != chilli }) }!!
        assertFalse(snapshot().isUnavailable(onion))
        run { c.repository.restoreUse(gone) }
        assertTrue(snapshot().isUnavailable(onion))
    }

    /** Told to be always with the frozen things, deleted, and brought back: still with the frozen things. */
    @Test
    fun anIngredientOfYoursBroughtBackKeepsItsAisle() {
        val name = "extra mature cheddar cheese"
        val lib = tracked(LibraryViewModel(c))
        assertNull(run { lib.save(EntryForm(name = name, aisle = AisleCode.DAIRY_EGGS)) })
        val id = c.library.edits.value.keys.single()
        run { c.repository.setOverride("cat:$id", AisleCode.FROZEN) }
        go(lib.reset(id))
        val undo = run { lib.events.first { it.undo != null } }.undo!!
        run { undo() }
        assertEquals(AisleCode.FROZEN.name, run { c.repository.overrideOf("cat:$id") }?.aisleCode)
    }
}
