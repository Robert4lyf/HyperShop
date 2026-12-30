package com.robert4lyf.hypershop.ui.review

import android.os.Looper
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.model.QtyBase
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.importing.ImportInput
import com.robert4lyf.hypershop.importing.ImportResult
import com.robert4lyf.hypershop.importing.PhotoStore
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.testutil.await
import com.robert4lyf.hypershop.testutil.awaitTrue
import com.robert4lyf.hypershop.testutil.readyJob
import com.robert4lyf.hypershop.ui.recipes.RecipesViewModel
import com.robert4lyf.hypershop.ui.util.factoryFor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

/** What was typed or decided on a review, or in Recipes, stands: Claude failing, or an older copy edited, takes none of it. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class EditsKeptTest {
    private lateinit var claude: MockWebServer
    private val cake get() = MockResponse().setBody(File("../../testdata/claude/synthetic-ok-cake.json").readText())
    private val refusal
        get() = MockResponse().setResponseCode(400).setBody("""{"type":"error","error":{"type":"invalid_request_error","message":"x"}}""")

    @Before
    fun up() {
        claude = MockWebServer().apply { start() }
    }

    @After
    fun down() = claude.shutdown()

    private fun keyed() = TestContainer.create(claude = claude, key = "sk-ant-test").also { it.reviewGate.acquire() }

    private fun ready(vm: ReviewViewModel) = (await(vm.state) { it is ReviewState.Ready && !it.ui.busy } as ReviewState.Ready).ui

    private fun ReviewUi.rows() = aisles.flatMap { it.second }

    private fun ReviewUi.said() = listOf(title, servings, book, page) + rows().map { Triple(it.key, it.quantity, it.inStock) }

    private fun until(
        vm: ReviewViewModel,
        ok: (ReviewUi) -> Boolean,
    ) = (await(vm.state) { it is ReviewState.Ready && ok(it.ui) } as ReviewState.Ready).ui

    private fun save(vm: ReviewViewModel) {
        vm.confirm()
        await(vm.state) { it is ReviewState.Added }
    }

    @Test
    fun claudeFailingAfterTheReviewWasLeftKeepsWhatWasDoneOnIt() {
        claude.enqueue(refusal.setHeadersDelay(1500, TimeUnit.MILLISECONDS))
        val c = keyed()
        val job = runBlocking { c.readyJob("2 onions", "200g herby zorblax", "3 carrots", claudePending = true) }
        val store = ViewModelStore()
        val vm = ViewModelProvider(store, factoryFor { ReviewViewModel(c, job) })[ReviewViewModel::class.java]
        until(vm) { it.retrying }
        vm.setInStock("cat:onion", true)
        vm.setServings(8)
        vm.setTitle("My stew")
        vm.addLine("1 lime")
        until(vm) { ui -> ui.rows().any { it.key == "cat:lime" } }
        vm.removeLine(vm.sheet("cat:carrot")!!.lines.single().id)
        val before = until(vm) { ui -> ui.rows().none { it.key == "cat:carrot" } }
        store.clear()
        awaitTrue { runBlocking { c.importJobs.get(job) }?.result?.claudeTried == true }
        val again = ready(ReviewViewModel(c, job))
        assertEquals(before.said(), again.said())
        assertTrue("why it wasn't Claude is still said", again.claudeNote != null)
    }

    /** The app closed in the background with an edit open: start-up is done with the edit, and Android opens it again. */
    @Test
    fun anEditOpenedAgainAfterTheAppWasClosedAsksAndKeeps() {
        val c = TestContainer.create()
        save(ReviewViewModel(c, runBlocking { c.readyJob("2 onions", title = "Stew") }).also { ready(it) })
        val recipes = RecipesViewModel(c).shown()
        recipes.editSaved(await(recipes.ui) { it.library.isNotEmpty() }.library.single())
        val job = nextReview(recipes)
        val vm = ReviewViewModel(c, job)
        assertTrue(!ready(vm).changed)
        vm.addLine("1 swede")
        until(vm) { it.changed && !it.busy }
        awaitTrue { runBlocking { c.importJobs.get(job) }?.result?.edited == true }
        runBlocking { c.importJobs.finishThrowaways() }
        val again = ReviewViewModel(c, job)
        assertTrue("Back asks, as it would have", ready(again).changed)
        again.addLine("1 leek")
        until(again) { ui -> ui.rows().any { it.key == "cat:leek" } }
        awaitTrue { runBlocking { c.importJobs.get(job) }?.result?.lines?.size == 3 }
        assertTrue("still not a recipe to review", runBlocking { c.importJobs.ready.first() }.isEmpty())
    }

    @Test
    fun aNameAndBookTypedWhileClaudeReadsStand() {
        for (reply in listOf(cake, refusal)) {
            claude.enqueue(reply.setHeadersDelay(1000, TimeUnit.MILLISECONDS))
            val c = keyed()
            val vm =
                ReviewViewModel(
                    c,
                    runBlocking { c.readyJob("2 onions", "herby zorblax", claudePending = true, title = "BEST Stew!!! | Site") },
                )
            until(vm) { it.retrying }
            vm.setTitle("Stew")
            vm.setBook("Simple", "142")
            until(vm) { it.book == "Simple" }
            val ui = until(vm) { !it.busy && !it.retrying }
            assertEquals(listOf("Stew", "Simple", "142"), listOf(ui.title, ui.book, ui.page))
        }
    }

    @Test
    fun theBookOfAPhotoThatCannotBeReadGoesWithTheLinesPasted() {
        claude.enqueue(refusal)
        claude.enqueue(refusal)
        val c = keyed()
        val photo = PhotoStore.saveBytes(c.context, byteArrayOf(1, 2, 3)).path
        val r =
            ImportResult(null, null, null, UnitLocale.METRIC, "PHOTO", claudePending = true, photo = photo, book = "Simple", page = "142")
        val vm = ReviewViewModel(c, runBlocking { c.importJobs.enqueueReady(ImportInput("", "Photo of a recipe"), r) })
        await(vm.state) { it is ReviewState.Failed }
        vm.useLines(listOf("2 onions"))
        assertEquals("Simple" to "142", ready(vm).let { it.book to it.page })
    }

    private fun RecipesViewModel.shown() = also { CoroutineScope(Dispatchers.Main).launch { ui.collect {} } }

    private fun nextReview(vm: RecipesViewModel): Long {
        var id: Long? = null
        val job = CoroutineScope(Dispatchers.Main).launch { id = vm.openReview.first() }
        awaitTrue {
            shadowOf(Looper.getMainLooper()).idle()
            id != null
        }
        job.cancel()
        return id!!
    }

    private fun AppContainer.import(vararg lines: String) =
        also {
            save(ReviewViewModel(it, runBlocking { it.readyJob(*lines) }).also(::ready))
        }

    private fun AppContainer.list() = runBlocking { repository.snapshot() }.liveItems.map { it.displayName }.toSet()

    private fun AppContainer.saved() =
        runBlocking {
            val r = repository.observeLibrary().first().single()
            r.title to repository.librarySource(r.recipeId)!!.second.map { it.raw }
        }

    /** "Edit" on the list's card, [change]d and saved. */
    private fun editOnList(
        c: AppContainer,
        vm: RecipesViewModel,
        useId: Long,
        change: (ReviewViewModel) -> Unit,
    ) {
        vm.edit(await(vm.ui) { ui -> ui.uses.any { it.useId == useId } }.uses.single { it.useId == useId })
        val review = ReviewViewModel(c, nextReview(vm))
        ready(review)
        change(review)
        until(review) { it.changed }
        save(review)
    }

    private fun dropCarrots(r: ReviewViewModel) {
        r.removeLine(r.sheet("cat:carrot")!!.lines.single().id)
    }

    @Test
    fun anEditOfTheListsOlderCopyLeavesTheRecipeCorrectedSince() {
        val c = TestContainer.create().import("200g plain flour", "2 onions", "3 carrots")
        val vm = RecipesViewModel(c).shown()
        val use = await(vm.ui) { it.uses.isNotEmpty() && it.library.isNotEmpty() }.uses.single().useId
        vm.editSaved(vm.ui.value.library.single())
        val e = ReviewViewModel(c, nextReview(vm))
        ready(e)
        e.editLine(e.sheet("cat:flour")!!.lines.single().id, "350g plain flour")
        until(e) { it.changed }
        e.setTitle("Better pie")
        until(e) { it.title == "Better pie" }
        save(e)
        editOnList(c, vm, use, ::dropCarrots)
        assertEquals("Better pie" to listOf("350g plain flour", "2 onions", "3 carrots"), c.saved())
        assertEquals(setOf("plain flour", "onion"), c.list())
    }

    /** With nothing corrected in Recipes, the list's Edit goes on correcting the saved recipe: also with two on the list. */
    @Test
    fun anEditOnTheListStillCorrectsTheSavedRecipe() {
        for (twice in listOf(false, true)) {
            val c = TestContainer.create().import("200g plain flour", "2 onions", "3 carrots")
            val vm = RecipesViewModel(c).shown()
            val use = await(vm.ui) { it.uses.isNotEmpty() }.uses.single().useId
            if (twice) runBlocking { c.repository.addSavedRecipe(c.repository.observeLibrary().first().single().recipeId) }
            editOnList(c, vm, use, ::dropCarrots)
            assertEquals(listOf("200g plain flour", "2 onions"), c.saved().second)
        }
    }

    @Test
    fun whatWasSwipedOffTheListStaysOffAfterAnEdit() {
        val c = TestContainer.create().import("2 onions", "3 carrots", "1 lime", "salt")
        val l = runBlocking { c.repository.snapshot() }
        runBlocking {
            c.repository.removeUnbought(l.itemByKey("cat:carrot")!!.id)
            c.repository.softDelete(l.itemByKey("cat:lime")!!.id)
        }
        val vm = RecipesViewModel(c).shown()
        editOnList(c, vm, await(vm.ui) { it.uses.isNotEmpty() }.uses.single().useId) { it.setTitle("Stew") }
        assertEquals(setOf("onion"), c.list())
    }

    /** Bought is not "at home": edited over and over, the row stays as it is, bought. */
    @Test
    fun whatIsBoughtStaysBoughtThroughEdits() {
        val c = TestContainer.create().import("2 onions", "3 carrots", "100g butter", "50g butter")
        val l = runBlocking { c.repository.snapshot() }
        runBlocking { for (k in listOf("cat:butter", "cat:carrot")) c.repository.tick(l.itemByKey(k)!!.id) }
        val vm = RecipesViewModel(c).shown()
        for (title in listOf("One", "Two", "Three")) {
            val use = runBlocking { c.repository.snapshot() }.uses.values.single { it.archivedAt == null }.id
            editOnList(c, vm, use) { r ->
                assertTrue(ready(r).rows().none { it.inStock })
                r.setTitle(title)
            }
            val now = runBlocking { c.repository.snapshot() }
            assertEquals(
                title,
                setOf("unsalted butter", "carrot"),
                now.liveItems.filter { now.isDone(it.id) }.map { it.displayName }.toSet(),
            )
        }
    }

    @Test
    fun aRecipeIsFoundByItsNewName() {
        val c = TestContainer.create().import("2 onions")
        val vm = RecipesViewModel(c).shown()
        val row = await(vm.ui) { it.library.isNotEmpty() }.library.single()
        vm.onSearchText("chilli")
        Snapshot.sendApplyNotifications()
        assertEquals(1, await(vm.ui) { it.terms == listOf("chilli") }.library.size)
        vm.renameSaved(row, "Friday bean pot")
        await(vm.ui) { it.all.single().title == "Friday bean pot" }
        vm.onSearchText("bean pot")
        Snapshot.sendApplyNotifications()
        assertEquals(1, await(vm.ui) { it.terms == listOf("bean pot") }.library.size)
    }

    @Test
    fun theOtherOfTwoStartsAtHomeWhenItAlwaysIs() {
        val c = TestContainer.create()
        val vm = ReviewViewModel(c, runBlocking { c.readyJob("2 onions", "25g butter or olive oil") })
        vm.swap(ready(vm).rows().firstNotNullOf { it.choice }.lineId)
        assertTrue(until(vm) { it.changed }.rows().single { it.key == "cat:olive_oil" }.inStock)
    }

    /** What the list holds of [raw] once its amount is set to [typed] on the review. */
    private fun set(
        raw: String,
        typed: String,
    ): Map<String, QtyBase> {
        val c = TestContainer.create()
        val vm = ReviewViewModel(c, runBlocking { c.readyJob("9 zorblaxes", raw) })
        assertTrue(vm.setAmount(vm.sheet(ready(vm).rows().first { "zorblax" !in it.key }.key)!!.lines.single().id, typed))
        until(vm) { it.changed }
        save(vm)
        val l = runBlocking { c.repository.snapshot() }
        return l.liveItems.filter { "zorblax" !in it.displayName }.associate { it.displayName to l.total(it.id) }
    }

    private fun of(
        name: String,
        line: String,
    ) = mapOf(name to TestContainer.create().ruleParser.parse(line).shopBase(UnitLocale.UK))

    @Test
    fun aBareNumberIsOfWhatWasCounted() {
        assertEquals(of("garlic", "4 cloves garlic"), set("2 garlic cloves", "4"))
        assertEquals(of("coriander", "2 bunches coriander"), set("1 bunch coriander", "2"))
        assertEquals(of("tomato purée", "3 tbsp tomato purée"), set("2 tbsp tomato puree", "3"))
        assertEquals(of("onion", "2 onions"), set("200g onions", "2"))
        // Each of them the 800 g the recipe says.
        assertEquals(of("chopped tomatoes", "1600g chopped tomatoes"), set("1 x 800g tin chopped tomatoes", "2"))
    }

    @Test
    fun aNumberOfLemonsIsLemons() {
        assertEquals(of("lemon", "2 lemons"), set("2 tbsp lemon juice", "2"))
        assertEquals(setOf("lemon"), set("2 tbsp lemon juice", "3 tbsp").keys)
    }

    /** "(250g)" was what two cups came to. */
    @Test
    fun aNewAmountIsNotTheOldOnesWeight() {
        val was = TestContainer.create().ruleParser.parse("250g plain flour").shopBase(UnitLocale.UK)
        val now = set("2 cups plain flour (250g)", "3 cups")
        assertEquals(setOf("plain flour"), now.keys)
        assertNotEquals(was, now.values.single())
    }

    /** Asked while a saved recipe is edited, and no answer: its amounts were corrected before this review, and stand. */
    @Test
    fun claudeFailingOnAnEditLeavesTheSavedAmounts() {
        val c = keyed()
        val first = ReviewViewModel(c, runBlocking { c.readyJob("2 onions", "200g plain flour") })
        ready(first)
        first.setAmount(first.sheet("cat:onion")!!.lines.single().id, "5")
        until(first) { ui -> ui.rows().any { it.key == "cat:onion" && it.quantity.orEmpty().startsWith("5") } }
        save(first)
        val vm = RecipesViewModel(c).shown()
        vm.editSaved(await(vm.ui) { it.library.isNotEmpty() }.library.single())
        val e = ReviewViewModel(c, nextReview(vm))
        val before = ready(e).said()
        claude.enqueue(refusal)
        e.retryWithClaude()
        val after = until(e) { it.claudeNote != null && !it.busy }
        assertEquals(before, after.said())
        save(e)
        val saved = runBlocking { c.repository.librarySource(c.repository.observeLibrary().first().single().recipeId)!!.second }
        assertEquals(com.robert4lyf.hypershop.core.model.Rational.of(5), saved.first { it.name == "onion" || it.name == "onions" }.quantity)
    }
}
