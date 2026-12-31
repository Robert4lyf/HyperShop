package com.robert4lyf.hypershop.ui.review

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.core.model.UnitLocale
import com.robert4lyf.hypershop.data.ImportJobEntity
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.importing.ImportError
import com.robert4lyf.hypershop.importing.ImportInput
import com.robert4lyf.hypershop.importing.ImportResult
import com.robert4lyf.hypershop.importing.JobState
import com.robert4lyf.hypershop.importing.SharedText
import com.robert4lyf.hypershop.testutil.TestContainer
import com.robert4lyf.hypershop.testutil.await
import com.robert4lyf.hypershop.testutil.awaitTrue
import com.robert4lyf.hypershop.testutil.readyJob
import com.robert4lyf.hypershop.ui.common.UiMessage
import com.robert4lyf.hypershop.ui.util.factoryFor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/** Claude's rows laid over the review, and lines pasted in a page's place: what December 2026's review found lost. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ReviewLeavingTest {
    private lateinit var claude: MockWebServer

    @Before
    fun up() {
        claude = MockWebServer().apply { start() }
    }

    @After
    fun down() = claude.shutdown()

    private fun keyed() = TestContainer.create(claude = claude, key = "sk-ant-test").also { it.reviewGate.acquire() }

    /** Claude's answer: each source line and the ingredient read from it. */
    private fun answer(vararg lines: Pair<String, String>): MockResponse {
        val read =
            buildJsonObject {
                put("status", "ok")
                put("title", JsonNull)
                put("servings", JsonNull)
                putJsonArray("ingredients") {
                    for ((raw, name) in lines) {
                        addJsonObject {
                            put("raw", raw)
                            put("name", name)
                            for (k in listOf(
                                "quantity",
                                "quantity_max",
                                "quantity_text",
                                "unit",
                                "alt_quantity",
                                "alt_unit",
                                "note",
                                "section",
                            )) {
                                put(k, JsonNull)
                            }
                            put("optional", false)
                            put("estimated", false)
                            put("aisle_suggestion", "SPICES_CONDIMENTS")
                        }
                    }
                }
                putJsonArray("source_urls") {}
            }
        val body =
            buildJsonObject {
                put("model", "claude-haiku-5-5")
                put("stop_reason", "end_turn")
                putJsonObject("usage") {
                    put("input_tokens", 900)
                    put("output_tokens", 300)
                }
                putJsonArray("content") {
                    addJsonObject {
                        put("type", "text")
                        put("text", JsonPrimitive(Json.encodeToString(JsonObject.serializer(), read)))
                    }
                }
            }
        return MockResponse().setBody(body.toString())
    }

    private fun ready(vm: ReviewViewModel) = (await(vm.state) { it is ReviewState.Ready && !it.ui.busy } as ReviewState.Ready).ui

    private fun byClaude(vm: ReviewViewModel) =
        (await(vm.state) { it is ReviewState.Ready && it.ui.badge == Badge.CLAUDE && !it.ui.busy } as ReviewState.Ready).ui

    private fun ReviewUi.atHome() = aisles.flatMap { it.second }.filter { it.inStock }.map { it.key }.toSet()

    /** A shared link whose page could not be had. */
    private fun AppContainer.failedJob(): Long =
        runBlocking {
            val url = "https://example.com/x"
            val id = db.dao().insertJob(ImportJobEntity(0, "RUNNING", """{"url":"$url"}""", null, null, clock()))
            importJobs.finish(id, ImportResult(url, null, null, UnitLocale.METRIC, "", error = ImportError.OFFLINE))
            id
        }

    @Test
    fun saltAndPepperStayAtHomeWhenClaudeReadsThemAsTwo() {
        claude.enqueue(answer("2 onions" to "onion", "Salt and pepper" to "salt", "Salt and pepper" to "black pepper"))
        val c = keyed()
        val vm = ReviewViewModel(c, runBlocking { c.readyJob("2 onions", "Salt and pepper", claudePending = true) })
        val ui = byClaude(vm)
        assertEquals(setOf("cat:salt", "cat:black_pepper"), ui.atHome())
        assertEquals(1, ui.addCount)
    }

    @Test
    fun aRowPutAtHomeByHandStaysThereUnderClaudesNameForIt() {
        claude.enqueue(answer("2 onions" to "onion", "herby zorblax" to "zorblax").setHeadersDelay(1, TimeUnit.SECONDS))
        val c = keyed()
        val job = runBlocking { c.readyJob("2 onions", "herby zorblax", claudePending = true) }
        val vm = ReviewViewModel(c, job)
        val before = (await(vm.state) { it is ReviewState.Ready } as ReviewState.Ready).ui
        val row = before.aisles.flatMap { it.second }.first { "zorblax" in it.key }
        assertEquals("name:herby zorblax", row.key)
        vm.setInStock(row.key, true)
        assertEquals(setOf("name:zorblax"), byClaude(vm).atHome())
        // Opened again it is as it was left.
        assertEquals(setOf("name:zorblax"), byClaude(ReviewViewModel(c, job)).atHome())
    }

    @Test
    fun anAnswerThatLandsAfterLeavingStartsItsNewRowsAsAnImportWould() {
        claude.enqueue(
            answer("herby zorblax" to "zorblax", "Salt and pepper" to "salt", "Salt and pepper" to "black pepper")
                .setHeadersDelay(1, TimeUnit.SECONDS),
        )
        val c = keyed()
        val job = runBlocking { c.readyJob("herby zorblax", "Salt and pepper", claudePending = true) }
        val vm = ReviewViewModel(c, job)
        await(vm.state) { it is ReviewState.Ready }
        vm.setInStock("name:herby zorblax", true)
        await(vm.state) { it is ReviewState.Ready && "name:herby zorblax" in it.ui.atHome() }
        // Back: the call goes on, and its answer is kept on the job.
        vm.stopRetry()
        awaitTrue { runBlocking { c.importJobs.get(job) }?.result?.lines?.size == 3 }
        val again = ReviewViewModel(c, job)
        assertEquals(setOf("name:zorblax", "cat:salt", "cat:black_pepper"), byClaude(again).atHome())
    }

    @Test
    fun linesPastedForAPageThatCouldNotBeHadWaitOnTheReadyCard() {
        val c = TestContainer.create()
        val job = c.failedJob()
        val vm = ReviewViewModel(c, job)
        await(vm.state) { it is ReviewState.Failed }
        vm.useLines(listOf("225g self-raising flour", "75g butter"))
        assertEquals(2, ready(vm).addCount)
        // "Review later", or Back.
        assertEquals(listOf(job), runBlocking { c.importJobs.ready.first() }.map { it.id })
        val again = ready(ReviewViewModel(c, job))
        assertEquals(2, again.addCount)
        assertEquals("https://example.com/x", again.url)
    }

    @Test
    fun leavingWhilePastedLinesAreReadKeepsTheAnswerAndPaysOnce() {
        claude.enqueue(answer("2 zorblaxes" to "zorblax").setHeadersDelay(1, TimeUnit.SECONDS))
        val c = keyed()
        val job = c.failedJob()
        val vm = ReviewViewModel(c, job)
        await(vm.state) { it is ReviewState.Failed }
        vm.useLines(listOf("2 zorblaxes"))
        awaitTrue { claude.requestCount == 1 }
        // Opened again while it is still being read: this waits for the same answer.
        val again = ReviewViewModel(c, job)
        assertEquals(listOf("name:zorblax"), byClaude(again).aisles.flatMap { it.second }.map { it.key })
        assertEquals(1, claude.requestCount)
    }

    @Test
    fun otherLinesPastedMeanwhileAreReadForThemselves() {
        claude.enqueue(answer("2 zorblaxes" to "zorblax").setHeadersDelay(1, TimeUnit.SECONDS))
        claude.enqueue(answer("1 frobnitz" to "frobnitz"))
        val c = keyed()
        val job = c.failedJob()
        val first = ReviewViewModel(c, job)
        await(first.state) { it is ReviewState.Failed }
        val second = ReviewViewModel(c, job)
        await(second.state) { it is ReviewState.Failed }
        first.useLines(listOf("2 zorblaxes"))
        awaitTrue { claude.requestCount == 1 }
        second.useLines(listOf("1 frobnitz"))
        assertEquals(listOf("name:frobnitz"), byClaude(second).aisles.flatMap { it.second }.map { it.key })
        // The first answer lands late, and leaves the job to the lines that took it over.
        byClaude(first)
        val kept = runBlocking { c.importJobs.get(job) }?.result?.lines.orEmpty().map { it.name }
        assertTrue("$kept", kept.isNotEmpty())
    }

    @Test
    fun cancelClosesAtOnceWhileClaudeReadsPastedLines() {
        claude.enqueue(answer("2 onions" to "onion").setHeadersDelay(4, TimeUnit.SECONDS))
        val c = keyed()
        val job = c.failedJob()
        val vm = ReviewViewModel(c, job)
        await(vm.state) { it is ReviewState.Failed }
        vm.useLines(listOf("2 onions"))
        awaitTrue { claude.requestCount == 1 }
        val from = System.nanoTime()
        vm.cancel()
        await(vm.state) { it == ReviewState.Cancelled }
        val ms = (System.nanoTime() - from) / 1_000_000
        assertTrue("$ms ms", ms < 2_000)
        // The answer that lands later doesn't bring it back.
        assertEquals(JobState.DISCARDING, runBlocking { c.importJobs.get(job) }?.state)
    }

    @Test
    fun aPageWithTwoRecipesSaysThisIsTheFirst() {
        fun recipe(
            name: String,
            line: String,
        ) = """{"@type":"Recipe","name":"$name","recipeIngredient":["$line"]}"""
        val ld = "[${recipe("Tacos", "8 tortillas")},${recipe("Salsa", "4 tomatoes")}]"
        val pages = MockWebServer().apply { start() }
        try {
            val html = "<html><head><script type=\"application/ld+json\">$ld</script></head></html>"
            pages.enqueue(MockResponse().setHeader("Content-Type", "text/html").setBody(html))
            val c = TestContainer.create(pages = pages)
            val url = pages.url("/tacos").toString()
            val read = runBlocking { c.importer.fromUrl(url, null) }
            assertEquals(2, read.recipesOnPage)
            val id =
                runBlocking {
                    val id = c.db.dao().insertJob(ImportJobEntity(0, "RUNNING", """{"url":"$url"}""", null, null, c.clock()))
                    c.importJobs.finish(id, read)
                    id
                }
            val vm = ReviewViewModel(c, id)
            assertEquals("This page has 2 recipes. This is the first one.", ready(vm).notice)
            // Still there after a change, and not on a page with one.
            vm.setInStock(ready(vm).aisles.first().second.first().key, true)
            await(vm.state) { it is ReviewState.Ready && it.ui.atHome().isNotEmpty() }
            assertEquals("This page has 2 recipes. This is the first one.", ready(vm).notice)
            assertEquals(null, ready(ReviewViewModel(c, runBlocking { c.readyJob("2 onions") })).notice)
        } finally {
            pages.shutdown()
        }
    }

    @Test
    fun aStapleTypedOnTheReviewIsStillToAddWhenItIsOpenedAgain() {
        val c = TestContainer.create()
        val job = runBlocking { c.readyJob("2 onions") }
        val vm = ReviewViewModel(c, job)
        ready(vm)
        vm.addLine("salt")
        await(vm.state) { it is ReviewState.Ready && it.ui.addCount == 2 }
        val again = ready(ReviewViewModel(c, job))
        assertEquals(2, again.addCount)
        assertEquals(emptySet<String>(), again.atHome())
    }

    @Test
    fun aStapleTypedBeforeClaudesAnswerLandsIsStillToAdd() {
        claude.enqueue(answer("2 onions" to "onion", "herby zorblax" to "zorblax").setHeadersDelay(1, TimeUnit.SECONDS))
        val c = keyed()
        val vm = ReviewViewModel(c, runBlocking { c.readyJob("2 onions", "herby zorblax", claudePending = true) })
        await(vm.state) { it is ReviewState.Ready }
        vm.addLine("salt")
        await(vm.state) { it is ReviewState.Ready && it.ui.addCount == 3 }
        val ui = byClaude(vm)
        assertEquals(emptySet<String>(), ui.atHome())
        assertEquals(3, ui.addCount)
    }

    @Test
    fun anAmountTypedForAZestSettlesItsWarning() {
        val c = TestContainer.create()
        val vm = ReviewViewModel(c, runBlocking { c.readyJob("zest of 2 lemons") })
        val row = ready(vm).aisles.flatMap { it.second }.single()
        assertTrue(row.checkReason.orEmpty(), row.check)
        assertTrue(vm.setAmount(vm.sheet(row.key)!!.lines.single().id, "3"))
        val after = await(vm.state) { it is ReviewState.Ready && it.ui.aisles.flatMap { a -> a.second }.single().quantity == "3" }
        assertEquals(false, (after as ReviewState.Ready).ui.aisles.flatMap { it.second }.single().check)
    }

    /** Back while the page loads, and it can't be had: it went without a word. On the card it says why, and can be tried again. */
    @Test
    fun aShareLeftWhileItLoadedWaitsOnTheCardEvenIfItFailed() {
        val c = TestContainer.create()
        val job = c.failedJob()
        assertEquals(listOf(job), runBlocking { c.importJobs.ready.first() }.map { it.id })
        val failed = await(ReviewViewModel(c, job).state) { it is ReviewState.Failed } as ReviewState.Failed
        assertEquals("You're offline.", failedText(failed))
        // Nothing to try again or read: not a page, or no recipe at all.
        for (e in listOf(ImportError.BLOCKED, ImportError.NOT_A_RECIPE)) {
            val id =
                runBlocking {
                    c.importJobs.enqueueReady(
                        ImportInput("https://example.com/y"),
                        ImportResult(null, null, null, UnitLocale.UK, ""),
                    )
                }
            runBlocking { c.importJobs.finish(id, ImportResult("https://example.com/y", null, null, UnitLocale.UK, "", error = e)) }
            assertEquals(JobState.FAILED, runBlocking { c.importJobs.get(id) }?.state)
        }
    }

    /** "Nan's lasagne / 500g beef mince / … / link": the link is what is read, but the words are not lost with it. */
    @Test
    fun whatAShareSaidBesideItsLinkIsOfferedWhenThePageGivesNothing() {
        val c = TestContainer.create()
        val input = SharedText.parse("Nan's lasagne\n500g beef mince\n1 onion\nhttps://example.com/login")!!
        val job = runBlocking { c.importJobs.enqueueReady(input, ImportResult(input.url, null, null, UnitLocale.UK, "")) }
        runBlocking { c.importJobs.finish(job, ImportResult(input.url, null, null, UnitLocale.UK, "", error = ImportError.HTTP)) }
        val failed = await(ReviewViewModel(c, job).state) { it is ReviewState.Failed } as ReviewState.Failed
        assertEquals(listOf("Nan's lasagne", "500g beef mince", "1 onion"), failed.candidates)
    }

    /** "Save recipe only" straight after an ingredient typed: it was said to be saved, and wasn't. */
    @Test
    fun saveRecipeOnlyKeepsWhatWasTypedJustBefore() {
        val c = TestContainer.create(background = true)
        val job = runBlocking { c.readyJob("2 onions", title = "Stew") }
        val vm = ReviewViewModel(c, job)
        await(vm.state) { it is ReviewState.Ready && !it.ui.busy }
        assertTrue(vm.addLine("1 swede"))
        vm.saveForLater()
        await(vm.state) { it is ReviewState.Added }
        assertEquals(listOf("Stew" to 2), runBlocking { c.repository.observeLibrary().first() }.map { it.title to it.lines })
    }

    /** Numbers in a caption are no recipe: the page, which only Claude can read, is still read. */
    @Test
    fun aCaptionWithNumbersIsNotTakenForTheRecipe() {
        val c = keyed()
        claude.enqueue(answer("200 g noodles" to "noodles"))
        val input = SharedText.parse("10 minute garlic noodles\n5 ingredients, one pan\nhttps://example.com/p/1")!!
        val page =
            ImportResult(
                input.url,
                "Garlic noodles",
                null,
                UnitLocale.UK,
                "text",
                pageText = "You need 200 g noodles",
                claudePending = true,
            )
        await(ReviewViewModel(c, runBlocking { c.importJobs.enqueueReady(input, page) }).state) { it is ReviewState.Ready }
        assertEquals(1, claude.requestCount)
    }

    /** The link opens on a form to log in: the recipe is in the message, so Claude isn't paid to read the form. */
    @Test
    fun aLogInPageIsNotReadInsteadOfTheRecipeThatCameWithIt() {
        val claude = MockWebServer().apply { start() }
        val c = TestContainer.create(claude = claude, key = "sk-ant-test")
        c.reviewGate.acquire()
        val input = SharedText.parse("Nan's lasagne\n500g beef mince\n1 onion\nhttps://example.com/p/1")!!
        val page =
            ImportResult(input.url, "Log in", null, UnitLocale.UK, "text", pageText = "Log in to see photos\n© 2026", claudePending = true)
        val job = runBlocking { c.importJobs.enqueueReady(input, page) }
        val failed = await(ReviewViewModel(c, job).state) { it is ReviewState.Failed } as ReviewState.Failed
        assertEquals(listOf("Nan's lasagne", "500g beef mince", "1 onion", "Log in to see photos", "© 2026"), failed.candidates)
        assertEquals(null, failed.reason)
        assertEquals(0, claude.requestCount)
        claude.shutdown()
    }

    private val split = arrayOf("2 onions" to "onion", "zorblax and frobnitz" to "zorblax", "zorblax and frobnitz" to "frobnitz")

    /** [hunt-23] A line put at home by hand that Claude reads as two things: both are at home, not only the first. */
    @Test
    fun bothHalvesOfALinePutAtHomeStayThereWhenClaudeSplitsIt() {
        claude.enqueue(answer(*split).setHeadersDelay(1, TimeUnit.SECONDS))
        val c = keyed()
        val job = runBlocking { c.readyJob("2 onions", "zorblax and frobnitz", claudePending = true) }
        val vm = ReviewViewModel(c, job)
        val before = (await(vm.state) { it is ReviewState.Ready } as ReviewState.Ready).ui
        vm.setInStock(before.aisles.flatMap { it.second }.single { "zorblax" in it.key }.key, true)
        assertEquals(setOf("name:zorblax", "name:frobnitz"), byClaude(vm).atHome())
        // Opened again it is as it was left.
        assertEquals(setOf("name:zorblax", "name:frobnitz"), byClaude(ReviewViewModel(c, job)).atHome())
    }

    /** [hunt-23] The same when the answer lands with the review gone: it is opened on both halves at home. */
    @Test
    fun bothHalvesAreAtHomeWhenTheAnswerLandsAfterTheReviewWasLeft() {
        claude.enqueue(answer(*split).setHeadersDelay(1500, TimeUnit.MILLISECONDS))
        val c = keyed()
        val job = runBlocking { c.readyJob("2 onions", "zorblax and frobnitz", claudePending = true) }
        val store = ViewModelStore()
        val vm = ViewModelProvider(store, factoryFor { ReviewViewModel(c, job) })[ReviewViewModel::class.java]
        val before = (await(vm.state) { it is ReviewState.Ready } as ReviewState.Ready).ui
        val key = before.aisles.flatMap { it.second }.single { "zorblax" in it.key }.key
        vm.setInStock(key, true)
        await(vm.state) { it is ReviewState.Ready && key in it.ui.atHome() }
        awaitTrue { runBlocking { c.importJobs.get(job) }?.result?.atHomeLines?.isNotEmpty() == true }
        // Back: the review is gone, the call goes on, and its answer is kept on the job.
        store.clear()
        awaitTrue { runBlocking { c.importJobs.get(job) }?.result?.lines?.size == 3 }
        assertEquals(setOf("name:zorblax", "name:frobnitz"), byClaude(ReviewViewModel(c, job)).atHome())
    }

    private fun ReviewUi.keys() = aisles.flatMap { it.second }.map { it.key }

    /** Both of what the tests below decide for a row have landed: at home, and moved to Frozen for this time. */
    private fun ReviewUi.atHomeInTheFreezer(key: String) =
        aisles.flatMap { it.second }.any { it.key == key && it.inStock && it.aisle == AisleCode.FROZEN }

    /**
     * [hunt-23] What was decided for a row goes with its last line. Something put at home, its line removed, and typed
     * in again later is a new row, to add like anything typed on the review: it came back "At home", and was never bought.
     */
    @Test
    fun whatWasDecidedForARowGoesWithItsLastLine() {
        val c = TestContainer.create()
        val job = runBlocking { c.readyJob("2 onions", "50g zorblax", "1 carrot") }
        val vm = ReviewViewModel(c, job)
        assertEquals(3, ready(vm).addCount)
        vm.setInStock("name:zorblax", true)
        vm.moveAisle("name:zorblax", AisleCode.FROZEN, always = false)
        await(vm.state) { it is ReviewState.Ready && it.ui.atHomeInTheFreezer("name:zorblax") }
        vm.removeLine(vm.sheet("name:zorblax")!!.lines.single().id)
        await(vm.state) { it is ReviewState.Ready && "name:zorblax" !in it.ui.keys() }
        assertTrue(vm.addLine("100g zorblax"))
        val typed = (await(vm.state) { it is ReviewState.Ready && "name:zorblax" in it.ui.keys() && !it.ui.busy } as ReviewState.Ready).ui
        assertEquals(emptySet<String>(), typed.atHome())
        assertEquals(3, typed.addCount)
        assertTrue(typed.aisles.flatMap { it.second }.single { it.key == "name:zorblax" }.aisle != AisleCode.FROZEN)
        // And opened again: still to add. A row that is still there keeps what was decided for it.
        vm.setInStock("cat:carrot", true)
        await(vm.state) { it is ReviewState.Ready && "cat:carrot" in it.ui.atHome() }
        awaitTrue { runBlocking { c.importJobs.get(job) }?.result?.inStockKeys == listOf("cat:carrot") }
        val again = ready(ReviewViewModel(c, job))
        assertEquals(setOf("cat:carrot"), again.atHome())
        assertEquals(2, again.addCount)
    }

    /** [hunt-23] Undo of removing a row's last line brings the row back as it was decided: at home, in the aisle it was moved to. */
    @Test
    fun undoOfRemovingARowsLastLineBringsBackWhatWasDecidedForIt() {
        val c = TestContainer.create()
        val vm = ReviewViewModel(c, runBlocking { c.readyJob("2 onions", "50g zorblax", "1 carrot") })
        ready(vm)
        val said = mutableListOf<UiMessage>()
        val watching = CoroutineScope(Dispatchers.Unconfined).launch { vm.events.collect { said += it } }
        vm.setInStock("name:zorblax", true)
        vm.moveAisle("name:zorblax", AisleCode.FROZEN, always = false)
        await(vm.state) { it is ReviewState.Ready && it.ui.atHomeInTheFreezer("name:zorblax") }
        vm.removeLine(vm.sheet("name:zorblax")!!.lines.single().id)
        await(vm.state) { it is ReviewState.Ready && "name:zorblax" !in it.ui.keys() }
        awaitTrue { said.any { it.undo != null && it.text.startsWith("Removed") } }
        runBlocking { said.first { it.text.startsWith("Removed") }.undo!!.invoke() }
        val back = (await(vm.state) { it is ReviewState.Ready && "name:zorblax" in it.ui.keys() && !it.ui.busy } as ReviewState.Ready).ui
        assertEquals(setOf("name:zorblax"), back.atHome())
        assertEquals(AisleCode.FROZEN, back.aisles.flatMap { it.second }.single { it.key == "name:zorblax" }.aisle)
        assertEquals(2, back.addCount)
        // Typed in again meanwhile, it is a row decided since: Undo puts the line back and leaves the row to add.
        vm.removeLine(vm.sheet("name:zorblax")!!.lines.single().id)
        await(vm.state) { it is ReviewState.Ready && "name:zorblax" !in it.ui.keys() }
        assertTrue(vm.addLine("100g zorblax"))
        await(vm.state) { it is ReviewState.Ready && "name:zorblax" in it.ui.keys() }
        awaitTrue { said.count { it.undo != null && it.text.startsWith("Removed") } == 2 }
        runBlocking { said.last { it.text.startsWith("Removed") }.undo!!.invoke() }
        await(vm.state) { it is ReviewState.Ready && vm.sheet("name:zorblax")?.lines?.size == 2 }
        assertEquals(emptySet<String>(), ready(vm).atHome())
        watching.cancel()
    }

    /** [hunt-23] Lines pasted for a page are cleaned and capped as shared ones are: no soft hyphen in a name, and 300 lines of 500. */
    @Test
    fun pastedLinesAreCleanedAndCappedAsSharedOnesAre() {
        val c = TestContainer.create()
        val job = c.failedJob()
        val vm = ReviewViewModel(c, job)
        await(vm.state) { it is ReviewState.Failed }
        vm.useLines(listOf("75g but\u00ADter\n\uFEFF2\u200B onions") + (1..400).map { "$it g ${"x".repeat(600)}" })
        val ui = ready(vm)
        assertTrue(ui.keys().toString(), ui.keys().containsAll(listOf("cat:butter", "cat:onion")))
        val kept = runBlocking { c.importJobs.get(job) }!!.result!!
        assertEquals(300, kept.rawLines.size)
        assertEquals(listOf("75g butter", "2 onions"), kept.rawLines.take(2))
        assertTrue(kept.rawLines.all { it.length <= 500 })
    }
}
